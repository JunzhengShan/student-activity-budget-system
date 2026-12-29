package edu.campus.budget.funds;

import java.util.*;
import java.math.BigDecimal;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.ObjectMapper;
import static edu.campus.budget.funds.FundsService.*;
import edu.campus.budget.funds.SettlementMapper.*;
import edu.campus.budget.funds.FundsMapper.Activity;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
class SettlementService {
    record Draft(String description, String overrunReason, Integer version) {}
    record Review(String result, String opinion, Integer version) {}
    record Submit(Integer version) {}
    record Voucher(long id, String originalName, String mimeType, String storageKey) {}

    private final SettlementMapper db;
    private final FundsService funds;
    private final VoucherStore store;
    private final ObjectMapper json;

    SettlementService(SettlementMapper db, FundsService funds, VoucherStore store, ObjectMapper json) {
        this.db=db;
        this.funds=funds;
        this.store=store;
        this.json=json;
    }

    public List<Round> rounds(long activity) {
        funds.activity(activity);
        boolean reviewer = funds.actor().reviewer();
        return db.rounds(activity).stream().filter(r -> !reviewer || !"DRAFT".equals(r.status())).toList();
    }

    public List<Round> pending() {
        return db.pending(funds.require(true));
    }

    private Round visible(long id) {
        Round round = found(db.find(id));
        funds.activity(round.activityId());
        if ("DRAFT".equals(round.status())) funds.require(false);
        return round;
    }

    private List<Voucher> files(Snapshot row) {
        return Arrays.asList(json.readValue(row.files(),Voucher[].class));
    }

    public Map<String,Object> detail(long id) {
        Round round = visible(id);
        return Map.of("round",round,"records",db.snapshots(id).stream().map(row -> Map.of(
            "expenseId",row.expenseId(),"category",row.category(),"purpose",row.purpose(),
            "expenseDate",row.expenseDate(),"amount",row.amount(),"files",files(row).stream()
                .map(f -> Map.of("id",f.id(),"originalName",f.originalName(),"mimeType",Objects.requireNonNullElse(f.mimeType(),"application/octet-stream"))).toList())).toList());
    }

    public ResponseEntity<FileSystemResource> download(long id, long file) {
        visible(id);
        Voucher voucher = found(db.snapshots(id).stream().flatMap(row -> files(row).stream())
            .filter(v -> v.id()==file).findFirst().orElse(null));
        return store.download(voucher.storageKey(),voucher.originalName());
    }

    private BigDecimal settlementTotal(long activity) {
        BigDecimal total = funds.mapper().spent(activity);
        check(total.compareTo(new BigDecimal("9999999999.99"))<=0, "累计实支超过共享结算表的金额上限");
        return total;
    }

    public Round draft(long activity) {
        Activity a = funds.executing(activity);
        List<Round> rounds = db.rounds(activity);
        Round last = rounds.isEmpty() ? null : rounds.get(0);
        if (last!=null && "DRAFT".equals(last.status())) return last;
        db.draft(a,last==null ? 1 : last.versionNo()+1,last==null ? null : last.description(),
            last==null ? null : last.overrunReason(),settlementTotal(activity));
        Round draft = db.rounds(activity).get(0);
        db.bindBudget(funds.actor().id(),draft.id(),a.budgetId());
        return draft;
    }

    public Round save(long id, Draft form) {
        Activity a = funds.executing(found(db.find(id)).activityId());
        Round round = db.find(id);
        state("DRAFT".equals(round.status()),"该申请已提交");
        version(form.version(),round.version());
        state(a.budgetId()==round.approvedBudgetId(),"批准预算已变更");
        db.save(id,text(form.description(),"结算说明",1000,false),text(form.overrunReason(),"超支说明",1000,false),
            settlementTotal(a.id()));
        return db.find(id);
    }

    public Round submit(long id, Submit form) {
        long user = funds.require(false).id();
        Activity a = funds.lock(found(db.find(id)).activityId());
        Round round = db.find(id);
        if (!"DRAFT".equals(round.status())) return round;
        version(form.version(),round.version());
        state("EXECUTING".equals(a.status()) && a.budgetId()==round.approvedBudgetId(),"活动状态或批准预算已变更");
        check(a.ended(),"活动尚未结束，暂不能提交结算");
        text(round.description(),"结算说明",1000,true);
        int unfinished = db.unfinished(a.id());
        check(unfinished==0,"还有 " + unfinished + " 笔支出未通过审核，请先处理草稿、待审核或已退回支出");
        BigDecimal spent = settlementTotal(a.id());
        if (spent.compareTo(a.budget())>0) text(round.overrunReason(),"超支说明",1000,true);
        int missing = db.missing(a.id());
        check(missing==0,"还有 " + missing + " 笔有效支出待补凭证");
        db.snapshot(id,a.id());
        db.submit(id,a.budget(),spent,user);
        funds.mapper().stage(a.id(),"SETTLEMENT_PENDING");
        funds.notifyReviewers(a,"SETTLEMENT_PENDING",a.name()+"提交了第 "+round.versionNo()+" 轮结算，请审核。","SUBMIT:"+id);
        return db.find(id);
    }

    public Round review(long id, Review form) {
        long reviewer = funds.require(true).id();
        Activity a = funds.lock(found(db.find(id)).activityId());
        Round round = db.find(id);
        state("PENDING".equals(round.status()) && "SETTLEMENT_PENDING".equals(a.status()),"该申请已处理或不在待审状态");
        version(form.version(),round.version());
        boolean pass = "APPROVED".equals(form.result());
        check(pass || "RETURNED".equals(form.result()),"请选择通过或退回");
        String opinion = text(form.opinion(),"审核意见",1000,!pass);
        db.review(id,reviewer,form.result(),opinion);
        db.finish(id,form.result());
        funds.mapper().stage(a.id(),pass ? "ARCHIVED" : "EXECUTING");
        funds.mapper().notifyUser(round.submittedBy(),a.id(),"SETTLEMENT_RESULT",
            a.name()+(pass ? "结算已通过，活动已归档。" : "结算已退回，请查看审核意见。"),"RESULT:"+id);
        return db.find(id);
    }
}
