package edu.campus.budget.budget;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BudgetReviewService {
    private final JdbcTemplate jdbc;
    public BudgetReviewService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean isReviewer(String username) {
        Integer count = jdbc.queryForObject("""
            SELECT COUNT(*) FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id
            JOIN sys_role r ON r.id=ur.role_id
            WHERE u.username=? AND u.enabled=TRUE AND r.code='REVIEWER'
            """, Integer.class, username);
        return count != null && count > 0;
    }
    public List<Map<String,Object>> pending(String username) {
        if (!isReviewer(username)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅审核人员可查看待审预算");
        return jdbc.queryForList("""
            SELECT b.id AS budget_id,b.version_no,b.total_amount,b.submitted_at,
                   a.id AS activity_id,a.name AS activity_name,o.name AS organization_name
            FROM budget_application b JOIN activity a ON a.id=b.activity_id
            JOIN organization o ON o.id=a.organization_id
            JOIN sys_user u ON u.username=? AND u.enabled=TRUE
            WHERE b.status='PENDING' AND a.status='BUDGET_PENDING'
              AND EXISTS (SELECT 1 FROM review_scope s WHERE s.reviewer_id=u.id AND s.organization_id=a.organization_id)
              AND EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
                          WHERE ur.user_id=u.id AND r.code='REVIEWER')
            ORDER BY b.submitted_at,b.id
            """, username);
    }
    public boolean canReview(String username, long activityId) {
        Integer count = jdbc.queryForObject("""
            SELECT COUNT(*) FROM activity a JOIN sys_user u ON u.username=? AND u.enabled=TRUE
            WHERE a.id=? AND a.status='BUDGET_PENDING'
              AND EXISTS (SELECT 1 FROM review_scope s WHERE s.reviewer_id=u.id AND s.organization_id=a.organization_id)
              AND EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
                          WHERE ur.user_id=u.id AND r.code='REVIEWER')
            """, Integer.class, username, activityId);
        return count != null && count > 0;
    }

    @Transactional
    public void review(String username, long activityId, long budgetId, String result, String opinion) {
        if (!Set.of("APPROVED", "RETURNED", "REJECTED").contains(result))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "审核结果无效");
        String comment = opinion == null ? "" : opinion.trim();
        if (comment.length() > 10000 || (!"APPROVED".equals(result) && comment.isEmpty()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "退回或驳回时必须填写意见，最多10000字");

        // All budget transitions lock the activity first, so simultaneous reviewers cannot both decide.
        List<Long> activity = jdbc.query("""
            SELECT a.id FROM activity a JOIN sys_user u ON u.username=? AND u.enabled=TRUE
            WHERE a.id=? AND a.status='BUDGET_PENDING'
              AND EXISTS (SELECT 1 FROM review_scope s WHERE s.reviewer_id=u.id AND s.organization_id=a.organization_id)
              AND EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
                          WHERE ur.user_id=u.id AND r.code='REVIEWER')
            FOR UPDATE
            """, (rs,n) -> rs.getLong(1), username, activityId);
        if (activity.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无审核权限或活动状态已变化");
        List<Map<String,Object>> rows = jdbc.queryForList("""
            SELECT id,submitted_by FROM budget_application
            WHERE id=? AND activity_id=? AND status='PENDING' FOR UPDATE
            """, budgetId, activityId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "该预算已处理或不属于此活动");
        Number submitter = (Number) rows.get(0).get("submitted_by");
        if (submitter == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "预算申请人信息缺失");
        Long reviewerId = jdbc.queryForObject("SELECT id FROM sys_user WHERE username=?", Long.class, username);
        jdbc.update("""
            INSERT INTO budget_review(budget_application_id,reviewer_id,result,opinion,reviewed_at)
            VALUES (?,?,?,?,CURRENT_TIMESTAMP)
            """, budgetId, reviewerId, result, comment);
        if (jdbc.update("UPDATE budget_application SET status=?,version=version+1 WHERE id=? AND status='PENDING'",
                result, budgetId) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "预算状态已变化");
        String activityStatus = "APPROVED".equals(result) ? "EXECUTING" : "BUDGET_PREPARATION";
        if (jdbc.update("UPDATE activity SET status=?,version=version+1 WHERE id=? AND status='BUDGET_PENDING'",
                activityStatus, activityId) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "活动状态已变化");
        String message = switch (result) {
            case "APPROVED" -> "预算审核已通过";
            case "RETURNED" -> "预算审核已退回，请查看意见";
            default -> "预算审核已驳回，请查看原因";
        };
        jdbc.update("""
            INSERT INTO notification(recipient_id,activity_id,type,content,dedup_key)
            VALUES (?,?,'BUDGET_REVIEWED',?,?)
            """, submitter.longValue(), activityId, message, "budget-reviewed:" + budgetId);
    }
}
