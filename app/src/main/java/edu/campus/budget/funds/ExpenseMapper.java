package edu.campus.budget.funds;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface ExpenseMapper {
    record Expense(long id, long activityId, long categoryId, String category, String amount,
                   String expenseDate, String purpose, String status, int version, String reason,
                   long budgetId, long creator, int roundNo, Long submittedBy, String submitter,
                   String opinion, String reviewer) {}
    record FileInfo(long id, long expenseId, String originalName, String mimeType, long fileSize) {}
    record Audit(String action, String operator, String time, String reason, String beforeData, String afterData) {}

    String LIST = """
        SELECT e.id,e.activity_id,e.category_id,c.name,CAST(e.amount AS CHAR),
               DATE_FORMAT(e.expense_date,'%Y-%m-%d'),e.purpose,e.status,e.version,l.reason,
               e.approved_budget_id,e.created_by,COALESCE(r.round_no,0),r.submitted_by,
               applicant.real_name AS submitter,r.opinion,reviewer.real_name AS reviewer
        FROM expense e JOIN expense_category c ON c.id=e.category_id
        LEFT JOIN expense_review r ON r.expense_id=e.id AND r.round_no=(
          SELECT MAX(prev.round_no) FROM expense_review prev WHERE prev.expense_id=e.id)
        LEFT JOIN sys_user applicant ON applicant.id=r.submitted_by
        LEFT JOIN sys_user reviewer ON reviewer.id=r.reviewer_id
        LEFT JOIN operation_log l ON l.business_type='EXPENSE' AND l.record_id=e.id AND l.action='VOID'
        """;

    @Select(LIST + " WHERE e.activity_id=#{activity} ORDER BY e.expense_date DESC,e.id DESC")
    List<Expense> all(long activity);

    @Select(LIST + " WHERE e.id=#{id}")
    Expense find(long id);

    @Insert("""
        INSERT INTO expense(activity_id,approved_budget_id,category_id,amount,expense_date,purpose,created_by,status)
        VALUES(#{a.id},#{a.budgetId},#{form.categoryId},#{form.amount},#{form.expenseDate},#{form.purpose},#{user},'DRAFT')
        """)
    void create(FundsMapper.Activity a, ExpenseService.Form form, long user);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("""
        UPDATE expense SET category_id=#{form.categoryId},amount=#{form.amount},expense_date=#{form.expenseDate},
          purpose=#{form.purpose},version=version+1 WHERE id=#{id}
        """)
    void edit(long id, ExpenseService.Form form);

    @Update("UPDATE expense SET status=#{status},version=version+1 WHERE id=#{id}")
    void transition(long id, String status);

    @Update("UPDATE expense SET version=version+1 WHERE id=#{id}")
    void bumpVersion(long id);

    @Insert("""
        INSERT INTO expense_review(expense_id,round_no,submitted_by,expense_snapshot,voucher_snapshot)
        VALUES(#{id},#{round},#{user},#{snapshot},#{vouchers})
        """)
    void submit(long id,int round,long user,String snapshot,String vouchers);

    @Update("""
        UPDATE expense_review SET reviewer_id=#{user},opinion=#{opinion},result=#{result},reviewed_at=NOW()
        WHERE expense_id=#{id} AND round_no=#{round} AND result='PENDING'
        """)
    int decide(long id,int round,long user,String result,String opinion);

    record Pending(long id,long activityId,String activity,String organization,String purpose,String amount,
                   String expenseDate,String category,String submitter,String submittedAt,int version,int roundNo) {}
    @Select("""
        SELECT e.id,a.id AS activity_id,a.name AS activity_name,o.name AS organization_name,e.purpose,CAST(e.amount AS CHAR),
               DATE_FORMAT(e.expense_date,'%Y-%m-%d'),c.name AS category_name,applicant.real_name,
               DATE_FORMAT(r.submitted_at,'%Y-%m-%d %H:%i'),e.version,r.round_no
        FROM activity a
        """ + FundsMapper.SCOPE + """
        JOIN organization o ON o.id=a.organization_id
        JOIN expense e ON e.activity_id=a.id AND e.status='PENDING'
        JOIN expense_category c ON c.id=e.category_id
        JOIN expense_review r ON r.expense_id=e.id AND r.result='PENDING'
        JOIN sys_user applicant ON applicant.id=r.submitted_by
        WHERE a.status='EXECUTING' ORDER BY r.submitted_at,e.id
        """)
    List<Pending> reviewQueue(@Param("actor") FundsAccess.Actor actor);

    @Select("""
        SELECT DISTINCT a.id FROM activity a
        """ + FundsMapper.SCOPE + """
        JOIN expense e ON e.activity_id=a.id AND e.status='PENDING'
        WHERE a.status='EXECUTING' ORDER BY a.id
        """)
    List<Long> pendingActivities(@Param("actor") FundsAccess.Actor actor);

    @Select("""
        SELECT f.storage_key, f.original_name
        FROM expense_attachment f JOIN expense_review r ON r.expense_id=f.expense_id
        WHERE f.expense_id=#{id} AND f.id=#{file} AND r.round_no=#{round}
          AND JSON_CONTAINS(r.voucher_snapshot,JSON_OBJECT('id',f.id))
        """)
    StoredFile historicalFile(long id,int round,long file);
    record Submitted(int roundNo,String result,String purpose,String amount,String files,String submitter,
                     String submittedAt,String reviewer,String opinion,String reviewedAt) {}

    @Select("""
        SELECT r.round_no,r.result,r.expense_snapshot->>'$.purpose',r.expense_snapshot->>'$.amount',
               CAST(r.voucher_snapshot AS CHAR),u.real_name AS submitter,DATE_FORMAT(r.submitted_at,'%Y-%m-%d %H:%i:%s'),
               v.real_name AS reviewer,r.opinion,DATE_FORMAT(r.reviewed_at,'%Y-%m-%d %H:%i:%s')
        FROM expense_review r JOIN sys_user u ON u.id=r.submitted_by
        LEFT JOIN sys_user v ON v.id=r.reviewer_id
        WHERE r.expense_id=#{id} ORDER BY r.round_no DESC
        """)
    List<Submitted> submissions(long id);

    record StoredFile(String key,String name) {}

    @Insert("""
        INSERT INTO operation_log(operator_id,business_type,record_id,action,before_data,after_data,reason)
        VALUES(#{user},'EXPENSE',#{id},#{action},#{before},#{after},#{reason})
        """)
    void log(long user, long id, String action, String before, String after, String reason);

    @Select("""
        SELECT action,u.real_name,DATE_FORMAT(l.created_at,'%Y-%m-%d %H:%i:%s'),reason,
               CAST(before_data AS CHAR),CAST(after_data AS CHAR)
        FROM operation_log l JOIN sys_user u ON u.id=l.operator_id
        WHERE business_type='EXPENSE' AND record_id=#{id} ORDER BY l.id DESC
        """)
    List<Audit> history(long id);

    // 共享表保留凭证原件。移除动作记在对应支出的日志中，所有当前查询统一排除。
    String ACTIVE_FILES = """
        (SELECT f.* FROM expense_attachment f WHERE NOT EXISTS (
          SELECT 1 FROM operation_log l WHERE l.business_type='EXPENSE' AND l.record_id=f.expense_id
            AND l.action='REMOVE' AND l.before_data->>'$.id'=CAST(f.id AS CHAR)
        ))
        """;

    @Select("""
        SELECT f.id,f.expense_id,f.original_name,f.mime_type,f.file_size
        FROM
        """ + ACTIVE_FILES + """
        f JOIN expense e ON e.id=f.expense_id
        WHERE e.activity_id=#{activity} ORDER BY f.id
        """)
    List<FileInfo> files(long activity);

    @Insert("""
        INSERT INTO expense_attachment(expense_id,original_name,storage_key,mime_type,file_size,uploaded_by)
        VALUES(#{expense},#{name},#{key},#{mime},#{size},#{user})
        """)
    void attach(long expense, String name, String key, String mime, long size, long user);

    @Select("SELECT storage_key FROM " + ACTIVE_FILES + " f WHERE expense_id=#{expense} AND id=#{file}")
    String storage(long expense, long file);
}
