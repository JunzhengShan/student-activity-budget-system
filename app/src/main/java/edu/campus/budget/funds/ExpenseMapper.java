package edu.campus.budget.funds;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface ExpenseMapper {
    record Expense(long id, long activityId, long categoryId, String category, String amount,
                   String expenseDate, String purpose, String status, int version, String reason) {}
    record FileInfo(long id, long expenseId, String originalName, String mimeType, long fileSize) {}
    record Audit(String action, String operator, String time, String reason, String beforeData, String afterData) {}

    String LIST = """
        SELECT e.id,e.activity_id,e.category_id,c.name,CAST(e.amount AS CHAR),
               DATE_FORMAT(e.expense_date,'%Y-%m-%d'),e.purpose,e.status,e.version,l.reason
        FROM expense e JOIN expense_category c ON c.id=e.category_id
        LEFT JOIN operation_log l ON l.business_type='EXPENSE' AND l.record_id=e.id AND l.action='VOID'
        """;

    @Select(LIST + " WHERE e.activity_id=#{activity} ORDER BY e.expense_date DESC,e.id DESC")
    List<Expense> all(long activity);

    @Select(LIST + " WHERE e.id=#{id}")
    Expense find(long id);

    @Insert("""
        INSERT INTO expense(activity_id,approved_budget_id,category_id,amount,expense_date,purpose,created_by)
        VALUES(#{a.id},#{a.budgetId},#{form.categoryId},#{form.amount},#{form.expenseDate},#{form.purpose},#{user})
        """)
    void create(FundsMapper.Activity a, ExpenseService.Form form, long user);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("""
        UPDATE expense SET category_id=#{form.categoryId},amount=#{form.amount},expense_date=#{form.expenseDate},
          purpose=#{form.purpose},version=version+1 WHERE id=#{id}
        """)
    void edit(long id, ExpenseService.Form form);

    @Update("UPDATE expense SET status='VOID',version=version+1 WHERE id=#{id}")
    void cancel(long id);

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
