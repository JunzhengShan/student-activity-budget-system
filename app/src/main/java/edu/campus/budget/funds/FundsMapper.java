package edu.campus.budget.funds;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.*;
import edu.campus.budget.funds.FundsAccess.Actor;

@Mapper
interface FundsMapper {
    record Activity(long id, String name, long organizationId, String organization, Long ownerId,
                    Long typeId, String status, String startDate, String endDate, boolean ended,
                    Long budgetId, BigDecimal budget) {}
    record Category(long id, String name, boolean enabled) {}
    record Line(long activityId, long categoryId, BigDecimal budget, BigDecimal spent) {}

    String SCOPE = """
        JOIN sys_user u ON u.id=#{actor.id} AND u.enabled=1
          AND EXISTS (SELECT 1 FROM sys_user_role ur JOIN sys_role role_code ON role_code.id=ur.role_id
                      WHERE ur.user_id=u.id AND role_code.code=IF(#{actor.reviewer}=1,'REVIEWER','OWNER'))
          AND ((#{actor.reviewer}=0 AND u.organization_id=a.organization_id AND EXISTS (SELECT 1 FROM organization org WHERE org.id=a.organization_id AND org.enabled=1))
           OR (#{actor.reviewer}=1 AND EXISTS (SELECT 1 FROM review_scope rs
               WHERE rs.reviewer_id=u.id AND rs.organization_id=a.organization_id)))
        """;

    String ACTIVITIES = """
        SELECT a.id,a.name,a.organization_id,o.name AS org_name,a.owner_id,a.type_id,a.status,
               DATE_FORMAT(a.start_time,'%Y-%m-%d'),DATE_FORMAT(a.end_time,'%Y-%m-%d'),
               COALESCE(a.end_time <= NOW(),FALSE) AS ended,b.id AS budget_id,b.total_amount
        FROM activity a JOIN organization o ON o.id=a.organization_id
        LEFT JOIN budget_application b ON b.activity_id=a.id AND b.status='APPROVED'
        """ + SCOPE;

    @Select(ACTIVITIES + " WHERE b.id IS NOT NULL AND a.status IN ('EXECUTING','SETTLEMENT_PENDING','ARCHIVED') ORDER BY a.id")
    List<Activity> activities(@Param("actor") Actor actor);

    @Select(ACTIVITIES + " WHERE a.id=#{id}")
    Activity activity(Actor actor, long id);

    @Select("SELECT id FROM activity WHERE id=#{id} FOR UPDATE")
    @Options(flushCache=Options.FlushCachePolicy.TRUE)
    Long lock(long id);

    @Update("UPDATE activity SET status=#{status},version=version+1 WHERE id=#{id}")
    void stage(long id, String status);

    @Select("SELECT id,name,enabled FROM expense_category ORDER BY id")
    List<Category> categories();

    @Select("SELECT COALESCE(SUM(amount),0) FROM expense WHERE activity_id=#{id} AND status='APPROVED'")
    BigDecimal spent(long id);

    @Select("SELECT COALESCE(SUM(amount),0) FROM expense WHERE activity_id=#{id} AND status='PENDING'")
    BigDecimal pendingAmount(long id);

    // 分别聚合预算和支出，避免同一类别存在多条明细时金额重复。
    @Select("""
        SELECT a.id,x.category_id,SUM(x.planned),SUM(x.spent)
        FROM activity a
        """ + SCOPE + """
        JOIN (
          SELECT b.activity_id,i.category_id,i.amount planned,0 spent
          FROM budget_item i JOIN budget_application b ON b.id=i.budget_application_id AND b.status='APPROVED'
          UNION ALL
          SELECT activity_id,category_id,0,amount FROM expense WHERE status='APPROVED'
        ) x ON x.activity_id=a.id
        GROUP BY a.id,x.category_id ORDER BY a.id,x.category_id
        """)
    List<Line> lines(@Param("actor") Actor actor);

    @Insert("""
        INSERT INTO notification(recipient_id,activity_id,type,content,dedup_key)
        VALUES(#{user},#{activity},#{type},#{text},#{key})
        ON DUPLICATE KEY UPDATE id=notification.id
        """)
    void notifyUser(long user, long activity, String type, String text, String key);

    @Select("""
        SELECT rs.reviewer_id FROM review_scope rs JOIN sys_user u ON u.id=rs.reviewer_id AND u.enabled=1
        JOIN sys_user_role ur ON ur.user_id=u.id JOIN sys_role r ON r.id=ur.role_id AND r.code='REVIEWER'
        WHERE rs.organization_id=#{org}
        """)
    List<Long> reviewers(long org);


    @Insert("""
        INSERT INTO notification(recipient_id,activity_id,type,content,dedup_key)
        SELECT a.owner_id,a.id,'SETTLEMENT_DUE',CONCAT(a.name,'已结束，请核对支出并办理结算。'),CONCAT('DUE:',a.id)
        FROM activity a JOIN budget_application b ON b.activity_id=a.id AND b.status='APPROVED'
        WHERE a.status='EXECUTING' AND a.owner_id IS NOT NULL AND a.end_time<=NOW()
          AND NOT EXISTS (SELECT 1 FROM settlement_application s WHERE s.activity_id=a.id AND s.submitted_at IS NOT NULL)
        ON DUPLICATE KEY UPDATE id=notification.id
        """)
    void remind();
}

