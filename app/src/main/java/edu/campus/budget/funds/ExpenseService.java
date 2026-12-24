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

    private Expense valid(long id) {
        Expense row = found(db.find(id));
        state("VALID".equals(row.status()),"作废支出不能再修改");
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
        Expense before = valid(id);
        version(form.version(),before.version());
        Execution prior = funds.execution(a);
        db.edit(id,validate(form));
        return finish(a,prior,id,"EDIT",before,null);
    }

    public Change cancel(long id, Cancel form) {
        Activity a = lockExpense(id);
        Expense before = valid(id);
        version(form.version(),before.version());
        String reason = text(form.reason(),"作废原因",1000,true);
        Execution prior = funds.execution(a);
        db.cancel(id);
        return finish(a,prior,id,"VOID",before,reason);
    }

    public long upload(long id, MultipartFile file) throws IOException {
        lockExpense(id);
        valid(id);
        var saved = store.save(file);
        db.attach(id,saved.name(),saved.key(),saved.mime(),saved.size(),funds.actor().id());
        long attachment = db.insertedId();
        log(id,"UPLOAD",null,Map.of("id",attachment,"name",saved.name()),null);
        return attachment;
    }

    private FileInfo file(long activity, long id, long attachment) {
        return found(db.files(activity).stream().filter(f -> f.expenseId()==id && f.id()==attachment).findFirst().orElse(null));
    }

    public void remove(long id, long attachment) {
        Activity a = lockExpense(id);
        valid(id);
        FileInfo info = file(a.id(),id,attachment);
        log(id,"REMOVE",info,null,null);
    }

    public ResponseEntity<FileSystemResource> download(long id, long attachment) {
        Activity a = funds.activity(found(db.find(id)).activityId());
        FileInfo info = file(a.id(),id,attachment);
        return store.download(found(db.storage(id,attachment)),info.originalName());
    }
}
