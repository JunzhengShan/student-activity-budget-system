package edu.campus.budget.funds;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;
import static edu.campus.budget.funds.FundsService.*;
import edu.campus.budget.funds.ExpenseMapper.*;
import edu.campus.budget.funds.FundsMapper.Activity;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED,rollbackFor=IOException.class)
class ExpenseService {
    record Form(Long categoryId, String amount, LocalDate expenseDate, String purpose, Integer version) {}
    record Submit(Integer version) {}
    record Review(String result, String opinion, Integer version) {}
    record Cancel(String reason, Integer version) {}
    record Change(long id, String status, Execution execution) {}

    private final FundsService funds;
    private final ExpenseMapper db;
    private final ObjectMapper json;
    private final VoucherStore store;

    ExpenseService(FundsService funds, ExpenseMapper db, ObjectMapper json, VoucherStore store) {
        this.funds=funds;
        this.db=db;
        this.json=json;
        this.store=store;
    }

    public List<Pending> queue() {
        return db.reviewQueue(funds.require(true));
    }

    public List<Long> pendingActivities() {
        return db.pendingActivities(funds.require(true));
    }

    public Map<String,Object> list(long activity) {
        Activity a = funds.activity(activity);
        return Map.of("records",db.all(activity),"files",db.files(activity),"execution",funds.execution(a));
    }

    public List<Audit> history(long id) {
        funds.activity(found(db.find(id)).activityId());
        return db.history(id);
    }

    private Form validate(Form form) {
        check(form.categoryId()!=null && funds.mapper().categories().stream().anyMatch(c -> c.enabled() && c.id()==form.categoryId()),
              "请选择有效的支出类别");
        check(form.amount()!=null && form.amount().matches("[0-9]{1,10}([.][0-9]{1,2})?")
              && new BigDecimal(form.amount()).signum()>0, "金额须大于零，整数最多 10 位，小数最多 2 位");
        check(form.expenseDate()!=null && form.expenseDate().getYear()>=1000 && form.expenseDate().getYear()<=9999,
              "请填写有效支出日期");
        return new Form(form.categoryId(),form.amount(),form.expenseDate(),text(form.purpose(),"支出用途",500,true),form.version());
    }

    // 同一活动的支出、凭证和结算先锁活动行，再读取最新状态。
    private Activity lockExpense(long id) {
        return funds.executing(found(db.find(id)).activityId());
    }

    private Expense editable(long id) {
        Expense row = found(db.find(id));
        state(Set.of("DRAFT","RETURNED").contains(row.status()),"只有草稿和已退回支出可以修改");
        return row;
    }

    private long log(long id, String action, Object before, Object after, String reason) {
        db.log(funds.actor().id(),id,action,before==null ? null : json.writeValueAsString(before),
            after==null ? null : json.writeValueAsString(after),reason);
        return db.insertedId();
    }

    private Change finish(Activity a, Execution prior, long id, String action, Expense before, String reason) {
        Expense row = db.find(id);
        long event = log(id,action,before,row,reason);
        Execution current = funds.execution(a);
        funds.warn(a,prior,current,event);
        return new Change(id,row.status(),current);
    }

    public Change create(long activity, Form form) {
        Activity a = funds.executing(activity);
        Execution prior = funds.execution(a);
        db.create(a,validate(form),funds.actor().id());
        return finish(a,prior,db.insertedId(),"CREATE",null,null);
    }

    public Change edit(long id, Form form) {
        Activity a = lockExpense(id);
        Expense before = editable(id);
        version(form.version(),before.version());
        Execution prior = funds.execution(a);
        db.edit(id,validate(form));
        return finish(a,prior,id,"EDIT",before,null);
    }

    public Change cancel(long id, Cancel form) {
        Activity a = lockExpense(id);
        Expense before = editable(id);
        version(form.version(),before.version());
        String reason = text(form.reason(),"作废原因",1000,true);
        Execution prior = funds.execution(a);
        db.transition(id,"VOID");
        return finish(a,prior,id,"VOID",before,reason);
    }

    public Change submit(long id, Submit form) {
        Activity a = lockExpense(id);
        Expense before = editable(id);
        version(form.version(),before.version());
        state(a.budgetId()==before.budgetId(),"批准预算已变更");
        List<FileInfo> vouchers = vouchers(before);
        long user = funds.actor().id();
        List<Long> reviewers = funds.mapper().reviewers(a.organizationId()).stream()
            .filter(r -> r!=user && r!=before.creator()).toList();
        state(!reviewers.isEmpty(),"该组织尚无可审核此笔支出的审核员");
        Execution prior = funds.execution(a);
        int round = before.roundNo()+1;
        db.submit(id,round,user,json.writeValueAsString(before),json.writeValueAsString(vouchers));
        db.transition(id,"PENDING");
        String description = a.name()+" · "+before.purpose()+" "+before.amount()+" 元待审核。";
        for (long reviewer : reviewers)
            funds.mapper().notifyUser(reviewer,a.id(),"EXPENSE_PENDING",description,"SUBMIT_EXPENSE:"+id+":"+round);
        return finish(a,prior,id,"SUBMIT",before,null);
    }

    private List<FileInfo> vouchers(Expense expense) {
        List<FileInfo> files = db.files(expense.activityId()).stream().filter(v -> v.expenseId()==expense.id()).toList();
        check(!files.isEmpty(),"请先上传支出凭证");
        for (FileInfo file : files)
            store.requireFile(found(db.storage(expense.id(),file.id())));
        return files;
    }

    public Change review(long id, Review form) {
        long reviewer = funds.require(true).id();
        Activity a = funds.lock(found(db.find(id)).activityId());
        Expense before = found(db.find(id));
        state("EXECUTING".equals(a.status()) && "PENDING".equals(before.status()),"该笔支出已处理或当前不可审核");
        version(form.version(),before.version());
        state(a.budgetId()==before.budgetId(),"批准预算已变更");
        state(before.submittedBy()!=null && reviewer!=before.submittedBy() && reviewer!=before.creator(),
            "不能审核本人登记或提交的支出");
        boolean pass = "APPROVED".equals(form.result());
        check(pass || "RETURNED".equals(form.result()),"请选择通过或退回");
        String opinion = text(form.opinion(),"审核意见",1000,!pass);
        if (pass) vouchers(before);
        Execution prior = funds.execution(a);
        state(db.decide(id,before.roundNo(),reviewer,form.result(),opinion)==1,"审核记录已变更");
        db.transition(id,form.result());
        String content = a.name()+" · "+before.purpose()+" "+before.amount()+" 元"+(pass?"已通过":"已退回")
            +(opinion.isBlank()?"。":"，意见："+opinion);
        funds.mapper().notifyUser(before.submittedBy(),a.id(),"EXPENSE_RESULT",
            content.codePointCount(0,content.length())>1000 ? content.substring(0,content.offsetByCodePoints(0,999))+"…" : content,
            "REVIEW_EXPENSE:"+id+":"+before.roundNo());
        return finish(a,prior,id,form.result(),before,opinion);
    }

    public Change reopen(long id, Cancel form) {
        Activity a = lockExpense(id);
        Expense before = found(db.find(id));
        version(form.version(),before.version());
        state("APPROVED".equals(before.status()),"仅审核通过的支出可发起更正");
        String reason = text(form.reason(),"更正原因",1000,true);
        Execution prior = funds.execution(a);
        db.transition(id,"DRAFT");
        return finish(a,prior,id,"REOPEN",before,reason);
    }

    public List<Submitted> submissions(long id) {
        funds.activity(found(db.find(id)).activityId());
        return db.submissions(id);
    }

    public ResponseEntity<FileSystemResource> historical(long id,int round,long file) {
        funds.activity(found(db.find(id)).activityId());
        var stored = found(db.historicalFile(id,round,file));
        return store.download(stored.key(),stored.name());
    }

    public long upload(long id, MultipartFile file) throws IOException {
        lockExpense(id);
        editable(id);
        var saved = store.save(file);
        db.attach(id,saved.name(),saved.key(),saved.mime(),saved.size(),funds.actor().id());
        long attachment = db.insertedId();
        db.bumpVersion(id);
        log(id,"UPLOAD",null,Map.of("id",attachment,"name",saved.name()),null);
        return attachment;
    }

    private FileInfo file(long activity, long id, long attachment) {
        return found(db.files(activity).stream().filter(f -> f.expenseId()==id && f.id()==attachment).findFirst().orElse(null));
    }

    public void remove(long id, long attachment) {
        Activity a = lockExpense(id);
        editable(id);
        FileInfo info = file(a.id(),id,attachment);
        log(id,"REMOVE",info,null,null);
        db.bumpVersion(id);
    }

    public ResponseEntity<FileSystemResource> download(long id, long attachment) {
        Activity a = funds.activity(found(db.find(id)).activityId());
        FileInfo info = file(a.id(),id,attachment);
        return store.download(found(db.storage(id,attachment)),info.originalName());
    }
}
