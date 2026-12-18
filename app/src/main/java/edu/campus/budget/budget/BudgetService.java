package edu.campus.budget.budget;

import edu.campus.budget.activity.ActivityService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BudgetService {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("99999999.99");
    private final JdbcTemplate jdbc;
    private final ActivityService activities;

    public BudgetService(JdbcTemplate jdbc, ActivityService activities) {
        this.jdbc = jdbc;
        this.activities = activities;
    }

    public List<Map<String,Object>> categories() {
        return jdbc.queryForList("SELECT id,name FROM expense_category WHERE enabled=TRUE ORDER BY id");
    }
    public List<Map<String,Object>> history(String user, long activityId) {
        activities.detail(user, activityId);
        return jdbc.queryForList("""
            SELECT b.id,b.version_no,b.status,b.total_amount,b.description,b.submitted_at,
                   r.result AS review_result,r.opinion AS review_opinion,r.reviewed_at, reviewer.real_name AS reviewer_name
            FROM budget_application b LEFT JOIN budget_review r ON r.budget_application_id=b.id
            LEFT JOIN sys_user reviewer ON reviewer.id=r.reviewer_id
            WHERE b.activity_id=? ORDER BY b.version_no DESC
            """, activityId);
    }
    public List<Map<String,Object>> items(String user, long activityId, long budgetId) {
        activities.detail(user, activityId);
        return jdbc.queryForList("""
            SELECT i.id,i.category_id,i.purpose,i.quantity,i.unit_price,i.amount,c.name AS category_name
            FROM budget_item i JOIN expense_category c ON c.id=i.category_id
            JOIN budget_application b ON b.id=i.budget_application_id
            WHERE b.activity_id=? AND b.id=? ORDER BY i.id
            """, activityId, budgetId);
    }
    public Map<String,Object> budget(String user, long activityId, long budgetId) {
        activities.detail(user, activityId);
        return jdbc.queryForList("""
            SELECT b.id,b.version_no,b.status,b.total_amount,b.description,b.submitted_at,
                   r.result AS review_result,r.opinion AS review_opinion,r.reviewed_at, reviewer.real_name AS reviewer_name
            FROM budget_application b LEFT JOIN budget_review r ON r.budget_application_id=b.id
            LEFT JOIN sys_user reviewer ON reviewer.id=r.reviewer_id
            WHERE b.activity_id=? AND b.id=?
            """, activityId, budgetId).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "预算不存在"));
    }

    private void lockEditableActivity(String user, long activityId) {
        List<Long> locked = jdbc.query("""
            SELECT a.id FROM activity a JOIN sys_user u ON u.organization_id=a.organization_id
            JOIN organization o ON o.id=u.organization_id AND o.enabled=TRUE
            WHERE a.id=? AND a.status='BUDGET_PREPARATION' AND u.username=? AND u.enabled=TRUE
              AND EXISTS(SELECT 1 FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id
                         WHERE ur.user_id=u.id AND r.code='OWNER')
            FOR UPDATE
            """, (rs, n) -> rs.getLong(1), activityId, user);
        if (locked.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "活动不存在、无权限或当前状态不可编制预算");
    }
    private void requireDraft(long activityId, long budgetId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM budget_application WHERE id=? AND activity_id=? AND status='DRAFT'",
            Integer.class, budgetId, activityId);
        if (count == null || count != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "预算不可修改，请刷新页面");
    }

    @Transactional
    public long createDraft(String user, long activityId) {
        lockEditableActivity(user, activityId);
        List<Map<String,Object>> existing = jdbc.queryForList(
            "SELECT id,status FROM budget_application WHERE activity_id=? ORDER BY version_no DESC LIMIT 1", activityId);
        if (!existing.isEmpty()) {
            String status = (String) existing.get(0).get("status");
            if ("DRAFT".equals(status)) return ((Number) existing.get(0).get("id")).longValue();
            if (!"RETURNED".equals(status) && !"REJECTED".equals(status))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "当前预算不可再次创建");
        }
        Integer version = jdbc.queryForObject("SELECT COALESCE(MAX(version_no),0)+1 FROM budget_application WHERE activity_id=?",
                Integer.class, activityId);
        jdbc.update("INSERT INTO budget_application(activity_id,version_no,status) VALUES (?,?,'DRAFT')", activityId, version);
        Long id = jdbc.queryForObject("SELECT id FROM budget_application WHERE activity_id=? AND version_no=?",
                Long.class, activityId, version);
        if (!existing.isEmpty() && "RETURNED".equals(existing.get(0).get("status"))) {
            long previousId = ((Number) existing.get(0).get("id")).longValue();
            jdbc.update("""
                INSERT INTO budget_item(budget_application_id,category_id,purpose,quantity,unit_price,amount)
                SELECT ?,category_id,purpose,quantity,unit_price,amount FROM budget_item WHERE budget_application_id=?
                """, id, previousId);
            jdbc.update("""
                UPDATE budget_application SET total_amount=(SELECT COALESCE(SUM(amount),0) FROM budget_item WHERE budget_application_id=?),
                  description=(SELECT old_description FROM (SELECT description AS old_description FROM budget_application WHERE id=?) old_budget)
                WHERE id=?
                """, id, previousId, id);
        }
        return id;
    }

    @Transactional
    public void addItem(String user, long activityId, long budgetId, BudgetItemForm f) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (f.getCategoryId()==null || f.getPurpose()==null || f.getPurpose().isBlank() || f.getPurpose().length()>500
                || f.getQuantity()==null || f.getUnitPrice()==null || f.getQuantity().signum()<=0
                || f.getUnitPrice().signum()<0 || f.getQuantity().stripTrailingZeros().scale()>0 || f.getUnitPrice().scale()>2
                || f.getQuantity().compareTo(MAX_QUANTITY)>0 || f.getUnitPrice().compareTo(MAX_AMOUNT)>0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请完整填写明细：数量须为大于等于1的整数，单价非负且最多两位小数");
        Integer enabled = jdbc.queryForObject("SELECT COUNT(*) FROM expense_category WHERE id=? AND enabled=TRUE",
                Integer.class, f.getCategoryId());
        if (enabled == null || enabled != 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "支出类别无效");
        BigDecimal amount = f.getQuantity().multiply(f.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = jdbc.queryForObject("SELECT total_amount FROM budget_application WHERE id=?", BigDecimal.class, budgetId);
        if (amount.compareTo(MAX_AMOUNT)>0 || total.add(amount).compareTo(MAX_AMOUNT)>0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "预算金额超过允许范围");
        jdbc.update("""
            INSERT INTO budget_item(budget_application_id,category_id,purpose,quantity,unit_price,amount)
            VALUES (?,?,?,?,?,?)
            """, budgetId, f.getCategoryId(), f.getPurpose().trim(), f.getQuantity(), f.getUnitPrice(), amount);
        refreshTotal(budgetId);
    }

    @Transactional
    public void deleteItem(String user, long activityId, long budgetId, long itemId) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (jdbc.update("DELETE FROM budget_item WHERE id=? AND budget_application_id=?", itemId, budgetId) != 1)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "预算明细不存在");
        refreshTotal(budgetId);
    }

    @Transactional
    public void saveDescription(String user, long activityId, long budgetId, String description) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (description == null || description.length() > 10000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "申请说明最多10000字");
        jdbc.update("UPDATE budget_application SET description=?,version=version+1 WHERE id=?", description.trim(), budgetId);
    }

    private boolean hasPendingItem(BudgetItemForm form) {
        return form.getCategoryId() != null || (form.getPurpose() != null && !form.getPurpose().isBlank())
                || form.getQuantity() != null || form.getUnitPrice() != null;
    }

    @Transactional
    public void saveDraft(String user, long activityId, long budgetId, String description, BudgetItemForm pendingItem) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (hasPendingItem(pendingItem)) addItem(user, activityId, budgetId, pendingItem);
        saveDescription(user, activityId, budgetId, description);
    }

    @Transactional
    public void addItemAndSaveDescription(String user, long activityId, long budgetId,
                                          String description, BudgetItemForm item) {
        addItem(user, activityId, budgetId, item);
        saveDescription(user, activityId, budgetId, description);
    }

    @Transactional
    public void submitDraft(String user, long activityId, long budgetId, String description, BudgetItemForm pendingItem) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (hasPendingItem(pendingItem)) addItem(user, activityId, budgetId, pendingItem);
        submit(user, activityId, budgetId, description);
    }

    @Transactional
    public void updateItem(String user, long activityId, long budgetId, long itemId, BudgetItemForm f) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (f.getCategoryId()==null || f.getPurpose()==null || f.getPurpose().isBlank() || f.getPurpose().length()>500
                || f.getQuantity()==null || f.getUnitPrice()==null || f.getQuantity().signum()<=0
                || f.getUnitPrice().signum()<0 || f.getQuantity().stripTrailingZeros().scale()>0 || f.getUnitPrice().scale()>2
                || f.getQuantity().compareTo(MAX_QUANTITY)>0 || f.getUnitPrice().compareTo(MAX_AMOUNT)>0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请完整填写明细：数量须为大于等于1的整数，单价非负且最多两位小数");
        Integer enabled = jdbc.queryForObject("SELECT COUNT(*) FROM expense_category WHERE id=? AND enabled=TRUE",
                Integer.class, f.getCategoryId());
        if (enabled == null || enabled != 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "支出类别无效");
        List<BigDecimal> previous = jdbc.query("SELECT amount FROM budget_item WHERE id=? AND budget_application_id=?",
                (rs,n) -> rs.getBigDecimal(1), itemId, budgetId);
        if (previous.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "预算明细不存在");
        BigDecimal amount = f.getQuantity().multiply(f.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = jdbc.queryForObject("SELECT total_amount FROM budget_application WHERE id=?", BigDecimal.class, budgetId);
        if (amount.compareTo(MAX_AMOUNT)>0 || total.subtract(previous.get(0)).add(amount).compareTo(MAX_AMOUNT)>0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "预算金额超过允许范围");
        jdbc.update("UPDATE budget_item SET category_id=?,purpose=?,quantity=?,unit_price=?,amount=? WHERE id=? AND budget_application_id=?",
                f.getCategoryId(), f.getPurpose().trim(), f.getQuantity(), f.getUnitPrice(), amount, itemId, budgetId);
        refreshTotal(budgetId);
    }
    private void refreshTotal(long budgetId) {
        jdbc.update("""
            UPDATE budget_application SET total_amount=(SELECT COALESCE(SUM(amount),0) FROM budget_item WHERE budget_application_id=?),
              version=version+1 WHERE id=?
            """, budgetId,budgetId);
    }

    @Transactional
    public void submit(String user, long activityId, long budgetId, String description) {
        lockEditableActivity(user, activityId);
        requireDraft(activityId, budgetId);
        if (description == null || description.isBlank() || description.length()>10000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "申请说明必填，最多10000字");
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM budget_item WHERE budget_application_id=?", Integer.class, budgetId);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请至少添加一条预算明细");
        Integer complete = jdbc.queryForObject("""
            SELECT COUNT(*) FROM activity WHERE id=? AND type_id IS NOT NULL AND start_time IS NOT NULL
              AND end_time IS NOT NULL AND location IS NOT NULL AND expected_people IS NOT NULL
            """, Integer.class, activityId);
        if (complete == null || complete != 1)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先补全活动信息");
        Integer reviewers = jdbc.queryForObject("""
            SELECT COUNT(DISTINCT u.id) FROM activity a JOIN review_scope s ON s.organization_id=a.organization_id
            JOIN sys_user u ON u.id=s.reviewer_id AND u.enabled=TRUE
            JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id AND r.code='REVIEWER'
            WHERE a.id=?
            """, Integer.class, activityId);
        if (reviewers == null || reviewers == 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该组织尚未分配审核人员，请联系管理员");
        if (jdbc.update("""
            UPDATE budget_application SET status='PENDING',description=?,submitted_by=(SELECT id FROM sys_user WHERE username=?),
              submitted_at=CURRENT_TIMESTAMP,version=version+1 WHERE id=? AND activity_id=? AND status='DRAFT'
            """, description.trim(),user,budgetId,activityId) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "预算状态已变化");
        jdbc.update("UPDATE activity SET status='BUDGET_PENDING',version=version+1 WHERE id=?",activityId);
        jdbc.update("""
            INSERT INTO notification(recipient_id,activity_id,type,content,dedup_key)
            SELECT DISTINCT u.id,a.id,'BUDGET_SUBMITTED','有新的预算申请待审核', CONCAT('budget-submitted:',?)
            FROM activity a JOIN review_scope s ON s.organization_id=a.organization_id
            JOIN sys_user u ON u.id=s.reviewer_id AND u.enabled=TRUE
            JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id AND r.code='REVIEWER'
            WHERE a.id=?
            """, budgetId, activityId);
    }
}
