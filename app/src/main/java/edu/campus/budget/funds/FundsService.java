package edu.campus.budget.funds;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import static edu.campus.budget.funds.Execution.money;
import edu.campus.budget.funds.FundsMapper.*;
import edu.campus.budget.funds.FundsAccess.Actor;

@Service
class FundsService {
    private final FundsMapper db;
    FundsMapper mapper() { return db; }
    private final FundsAccess access;

    FundsService(FundsMapper db, FundsAccess access) {
        this.db = db;
        this.access = access;
    }

    Actor actor() {
        Actor user = access.current();
        if (user == null) throw new ResponseStatusException(UNAUTHORIZED, "请先登录");
        return user;
    }

    Actor require(boolean reviewer) {
        Actor user = actor();
        if (user.reviewer() != reviewer) throw new ResponseStatusException(FORBIDDEN, "当前角色没有此操作权限");
        return user;
    }

    static void check(boolean valid, String reason) {
        if (!valid) throw new ResponseStatusException(BAD_REQUEST, reason);
    }

    static void state(boolean valid, String reason) {
        if (!valid) throw new ResponseStatusException(CONFLICT, reason);
    }

    static <T> T found(T value) {
        if (value == null) throw new ResponseStatusException(NOT_FOUND, "记录不存在或不在访问范围内");
        return value;
    }

    static void version(Integer expected, int actual) {
        check(expected != null, "缺少版本号");
        state(expected == actual, "记录已变更，请刷新后再试");
    }

    static String text(String raw, String label, int max, boolean required) {
        String value = raw == null ? "" : raw.strip();
        check(!required || !value.isBlank(), "请填写" + label);
        check(value.length() <= max, label + "不能超过 " + max + " 字");
        return value;
    }

    Activity activity(long id) {
        Activity a = found(db.activity(actor(), id));
        state(a.budgetId() != null, "活动尚未取得批准预算");
        return a;
    }

    Activity lock(long id) {
        found(db.lock(id));
        return activity(id);
    }

    Activity executing(long id) {
        require(false);
        Activity a = lock(id);
        state("EXECUTING".equals(a.status()), "结算待审或已归档，支出和凭证已锁定");
        state(a.ownerId()!=null && a.typeId()!=null && a.startDate()!=null && a.endDate()!=null,
              "活动信息不完整，请先补齐负责人、类型和起止时间");
        return a;
    }

    Execution execution(Activity a) {
        return Execution.calculate(a.budget(), db.spent(a.id()), db.pendingAmount(a.id()));
    }

    void notifyReviewers(Activity a, String type, String content, String key) {
        List<Long> recipients = db.reviewers(a.organizationId());
        if ("SETTLEMENT_PENDING".equals(type))
            state(!recipients.isEmpty(), "该组织尚未分配启用的审核人员，请联系管理员");
        for (long id : recipients) db.notifyUser(id, a.id(), type, content, key);
    }

    void warn(Activity a, Execution before, Execution after, long event) {
        if (after.projectedLevel().compareTo(before.projectedLevel())>0
                && after.projectedLevel().compareTo(after.warningLevel())>0) {
            String prediction = switch (after.projectedLevel()) {
                case OVER_BUDGET -> "预计超支 " + after.projectedOverrun() + " 元";
                case LIMIT_REACHED -> "预计用完预算";
                default -> "预计执行率 " + after.projectedRate() + "%，接近预算上限";
            };
            String content = a.name()+"含待审支出 "+after.pendingAmount()+" 元，"+prediction+"。";
            String key = "FORECAST:"+event;
            db.notifyUser(a.ownerId(),a.id(),"BUDGET_WARNING",content,key);
            if (after.projectedLevel()==Execution.Level.OVER_BUDGET)
                notifyReviewers(a,"BUDGET_WARNING",content,key);
        }
        if (after.warningLevel().compareTo(before.warningLevel()) <= 0) return;
        String message = a.name() + switch (after.warningLevel()) {
            case NEAR_LIMIT -> "接近预算上限，当前执行率 " + after.executionRate() + "%。";
            case LIMIT_REACHED -> "预算已用完。";
            case OVER_BUDGET -> "已超支 " + after.overrunAmount() + " 元。";
            default -> "";
        };
        String key = "EXPENSE:" + event + ":" + after.warningLevel();
        db.notifyUser(a.ownerId(), a.id(), "BUDGET_WARNING", message, key);
        if (after.warningLevel() == Execution.Level.OVER_BUDGET)
            notifyReviewers(a, "BUDGET_WARNING", message, key);
    }

    record Overview(long id, String name, long organizationId, String organization, String status,
                    String startDate, String endDate, boolean ended) {}
    Map<String,Object> workspace() {
        Actor user = actor();
        return Map.of("actor", user, "categories", db.categories(),
            "activities", db.activities(user).stream().map(a -> new Overview(a.id(),a.name(),a.organizationId(),
            a.organization(),a.status(),a.startDate(),a.endDate(),a.ended())).toList());
    }

    record Comparison(long id, String name, String budget, String spent, String variance, String share) {}
    record Report(Comparison total, List<Comparison> activities, List<Comparison> categories) {}

    private static class Totals {
        BigDecimal budget = BigDecimal.ZERO;
        BigDecimal spent = BigDecimal.ZERO;
        void add(Line l) {
            budget = budget.add(l.budget());
            spent = spent.add(l.spent());
        }
        Comparison result(long id, String name, BigDecimal base) {
            return new Comparison(id,name,money(budget),money(spent),money(spent.subtract(budget)),
                base.signum()==0 ? null : spent.movePointRight(2).divide(base,2,RoundingMode.HALF_UP).toPlainString());
        }
    }

    @Transactional(readOnly=true)
    public Report report(Long organizationId, Long activityId, Long categoryId, LocalDate from, LocalDate to) {
        check(from==null || to==null || !to.isBefore(from), "结束日期不能早于开始日期");
        Actor user = actor();
        List<Activity> scope = db.activities(user).stream().filter(a ->
            (activityId==null || activityId==a.id()) && (organizationId==null || organizationId==a.organizationId())
            && (from==null || a.endDate()!=null && !LocalDate.parse(a.endDate()).isBefore(from))
            && (to==null || a.startDate()!=null && !LocalDate.parse(a.startDate()).isAfter(to))).toList();
        return summarize(scope, db.lines(user), db.categories(), categoryId);
    }

    @Transactional(readOnly=true)
    public List<Report> references(long id) {
        Actor user = actor();
        Activity target = found(db.activity(user,id));
        if (target.typeId()==null) return List.of();
        List<Line> lines = db.lines(user);
        List<Category> categories = db.categories();
        return db.activities(user).stream().filter(a -> a.id()!=id && target.typeId().equals(a.typeId())
            && a.status().equals("ARCHIVED")).map(a -> summarize(List.of(a),lines,categories,null)).toList();
    }

    private Report summarize(List<Activity> scope, List<Line> lines, List<Category> categories, Long filter) {
        Map<Long,Totals> byActivity = new HashMap<>(), byCategory = new HashMap<>();
        for (Activity a : scope) byActivity.put(a.id(),new Totals());
        Totals total = new Totals();
        BigDecimal base = BigDecimal.ZERO;
        for (Line l : lines) {
            if (!byActivity.containsKey(l.activityId())) continue;
            base = base.add(l.spent());
            if (filter!=null && filter!=l.categoryId()) continue;
            total.add(l);
            byActivity.get(l.activityId()).add(l);
            byCategory.computeIfAbsent(l.categoryId(), k -> new Totals()).add(l);
        }
        List<Comparison> activities = new ArrayList<>(), rows = new ArrayList<>();
        for (Activity a : scope) activities.add(byActivity.get(a.id()).result(a.id(),a.name(),base));
        for (Category c : categories) if (byCategory.containsKey(c.id()))
            rows.add(byCategory.get(c.id()).result(c.id(),c.name(),base));
        return new Report(total.result(0,"合计",base),activities,rows);
    }
}
