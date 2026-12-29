package edu.campus.budget.funds;

import java.util.List;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.*;

@Mapper
interface SettlementMapper {
    record Round(long id, long activityId, long approvedBudgetId, int versionNo, String status, int version,
                 String description, String overrunReason, String approvedAmount, String actualAmount, String variance,
                 Long submittedBy, String submittedAt, String reviewer, String opinion, String reviewedAt) {}
    record Snapshot(long expenseId, String category, String amount, String expenseDate, String purpose, String files) {}

    String ROUNDS = """
        SELECT s.id,s.activity_id,
               COALESCE((SELECT l.after_data->>'$.approvedBudgetId' FROM operation_log l
                          WHERE l.business_type='SETTLEMENT' AND l.record_id=s.id AND l.action='CREATE'
                          ORDER BY l.id LIMIT 1),
                        (SELECT b.id FROM budget_application b WHERE b.activity_id=s.activity_id AND b.status='APPROVED'),
                        0) AS budget_id,s.version_no,s.status,s.version,s.description,s.overrun_reason,
               CAST(s.approved_amount AS CHAR),CAST(s.actual_amount AS CHAR),CAST(s.variance AS CHAR),s.submitted_by,
               DATE_FORMAT(s.submitted_at,'%Y-%m-%d %H:%i:%s'),reviewer.real_name,r.opinion,
               DATE_FORMAT(r.reviewed_at,'%Y-%m-%d %H:%i:%s')
        FROM settlement_application s LEFT JOIN settlement_review r ON r.settlement_application_id=s.id
        LEFT JOIN sys_user reviewer ON reviewer.id=r.reviewer_id
        """;

    @Select(ROUNDS + " WHERE s.id=#{id}")
    Round find(long id);

    @Select(ROUNDS + " WHERE s.activity_id=#{activity} ORDER BY s.version_no DESC")
    List<Round> rounds(long activity);

    @Select(ROUNDS + " JOIN activity a ON a.id=s.activity_id " + FundsMapper.SCOPE +
        " WHERE s.status='PENDING' ORDER BY s.submitted_at")
    List<Round> pending(@Param("actor") FundsAccess.Actor actor);

    @Insert("""
        INSERT INTO settlement_application(activity_id,version_no,description,overrun_reason,approved_amount,actual_amount,variance)
        VALUES(#{a.id},#{number},#{description},#{reason},#{a.budget},#{spent},#{spent}-#{a.budget})
        """)
    void draft(FundsMapper.Activity a, int number, String description, String reason, BigDecimal spent);

    // 共享结算表没有预算外键，建草稿时保留原始批准版本，提交时锁定活动再核对。
    @Insert("""
        INSERT INTO operation_log(operator_id,business_type,record_id,action,after_data)
        VALUES(#{user},'SETTLEMENT',#{id},'CREATE',JSON_OBJECT('approvedBudgetId',#{budget}))
        """)
    void bindBudget(long user, long id, long budget);

    @Update("""
        UPDATE settlement_application SET description=#{description},overrun_reason=#{reason},
          actual_amount=#{spent},variance=#{spent}-approved_amount,version=version+1 WHERE id=#{id}
        """)
    void save(long id, String description, String reason, BigDecimal spent);

    @Select("""
        SELECT COUNT(*) FROM expense e WHERE e.activity_id=#{activity} AND e.status='APPROVED'
         AND NOT EXISTS (SELECT 1 FROM
        """ + ExpenseMapper.ACTIVE_FILES + """
        f WHERE f.expense_id=e.id)
        """)
    int missing(long activity);

    @Select("SELECT COUNT(*) FROM expense WHERE activity_id=#{activity} AND status NOT IN ('APPROVED','VOID')")
    int unfinished(long activity);

    @Insert("""
        INSERT INTO settlement_expense_snapshot
          (settlement_application_id,expense_id,amount,expense_date,category_name,purpose,voucher_snapshot)
        SELECT #{id},e.id,e.amount,e.expense_date,c.name,e.purpose,
          (SELECT JSON_ARRAYAGG(JSON_OBJECT('id',f.id,'originalName',f.original_name,
                  'mimeType',f.mime_type,'storageKey',f.storage_key))
           FROM
        """ + ExpenseMapper.ACTIVE_FILES + """
        f WHERE f.expense_id=e.id)
        FROM expense e JOIN expense_category c ON c.id=e.category_id
        WHERE e.activity_id=#{activity} AND e.status='APPROVED'
        """)
    void snapshot(long id, long activity);

    @Select("""
        SELECT expense_id,category_name,CAST(amount AS CHAR),DATE_FORMAT(expense_date,'%Y-%m-%d'),purpose,
               CAST(voucher_snapshot AS CHAR)
        FROM settlement_expense_snapshot WHERE settlement_application_id=#{id} ORDER BY expense_id
        """)
    List<Snapshot> snapshots(long id);

    @Update("""
        UPDATE settlement_application SET status='PENDING',approved_amount=#{budget},actual_amount=#{spent},
          variance=#{spent}-#{budget},submitted_by=#{user},submitted_at=NOW(),version=version+1 WHERE id=#{id}
        """)
    void submit(long id, BigDecimal budget, BigDecimal spent, long user);

    @Insert("""
        INSERT INTO settlement_review(settlement_application_id,reviewer_id,result,opinion,reviewed_at) VALUES(#{id},#{user},#{result},#{opinion},NOW())
        """)
    void review(long id, long user, String result, String opinion);

    @Update("UPDATE settlement_application SET status=#{result},version=version+1 WHERE id=#{id}")
    void finish(long id, String result);
}
