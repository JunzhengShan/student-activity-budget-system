package edu.campus.budget.activity;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import java.security.Principal;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.validation.BindingResult;
import edu.campus.budget.budget.BudgetReviewService;
import java.math.BigDecimal;

@Controller
public class ActivityController {

    private final ActivityService activityService;
    private final BudgetReviewService budgetReviews;
    private final ActivityMapper mapper;

    public ActivityController(ActivityService activityService, BudgetReviewService budgetReviews, ActivityMapper mapper) {
        this.mapper = mapper;
        this.activityService = activityService;
        this.budgetReviews = budgetReviews;
    }

    @GetMapping("/")
    public String home(Model model, Principal principal, HttpServletRequest request) {
        if (request.isUserInRole("MEMBER")) {
            model.addAttribute("summaries", mapper.memberSummary(principal.getName()));
            return "member";
        }
        if (request.isUserInRole("ADMIN") && !request.isUserInRole("OWNER") && !request.isUserInRole("REVIEWER"))
            return "forward:/admin";
        model.addAttribute("tasks", mapper.tasks(principal.getName()).stream()
            .filter(row -> !"EXECUTING".equals(row.status()) || row.expenseCount()>0)
            .toList());
        if (budgetReviews.isReviewer(principal.getName())) {
            model.addAttribute("activities",activityService.list(principal.getName(),null));
            return "reviewer";
        }
        var ledger=mapper.ledger(principal.getName());
        BigDecimal budget=BigDecimal.ZERO, spent=BigDecimal.ZERO, pending=BigDecimal.ZERO;
        for (var item:ledger) {
            budget=budget.add(item.budget());
            spent=spent.add(item.spent());
            pending=pending.add(item.pending());
        }
        model.addAttribute("ledger",ledger);
        model.addAttribute("totals",edu.campus.budget.funds.Execution.calculate(budget,spent,pending));
        model.addAttribute("activities",activityService.list(principal.getName(),null));
        return "index";
    }

    @GetMapping("/activities")
    public String list(@RequestParam(required=false) String keyword, Principal principal, Model model) {
        model.addAttribute("activities", activityService.list(principal.getName(), keyword));
        model.addAttribute("keyword", keyword);
        model.addAttribute("owner", activityService.isOwner(principal.getName()));
        model.addAttribute("reviewer", budgetReviews.isReviewer(principal.getName()));
        return "activities/list";
    }

    @GetMapping("/activities/{id}")
    public String detail(@PathVariable long id, Principal principal, Model model) {
        model.addAttribute("activity", activityService.detail(principal.getName(), id));
        model.addAttribute("owner", activityService.isOwner(principal.getName()));
        model.addAttribute("canEdit", activityService.canEdit(principal.getName(), id));
        return "activities/detail";
    }

    @GetMapping("/activities/new")
    public String createForm(Principal principal, Model model) {
        activityService.requireOwner(principal.getName());
        ActivityForm form = new ActivityForm();
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        form.setStartTime(now);
        form.setEndTime(now);
        model.addAttribute("activityForm", form);
        model.addAttribute("types", activityService.types());
        return "activities/form";
    }

    @PostMapping("/activities")
    public String create(@ModelAttribute ActivityForm activityForm, BindingResult errors, Principal principal, Model model) {
        activityService.requireOwner(principal.getName());
        activityService.validate(activityForm, errors);
        if (errors.hasErrors()) {
            model.addAttribute("types", activityService.types());
            return "activities/form";
        }
        activityService.create(principal.getName(), activityForm);
        return "redirect:/activities?created";
    }

    @GetMapping("/activities/{id}/edit")
    public String editForm(@PathVariable long id, Principal principal, Model model) {
        activityService.requireOwner(principal.getName());
        ActivityView a = activityService.detail(principal.getName(), id);
        if (!activityService.canEdit(principal.getName(), id))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "该活动当前不可编辑");
        ActivityForm f = new ActivityForm();
        f.setName(a.name()); f.setTypeId(a.typeId()); f.setStartTime(a.startTime()); f.setEndTime(a.endTime());
        f.setLocation(a.location()); f.setExpectedPeople(a.expectedPeople()); f.setDescription(a.description());
        f.setVersion(a.version());
        model.addAttribute("activityForm", f);
        model.addAttribute("types", activityService.types());
        model.addAttribute("activityId", id);
        return "activities/form";
    }

    @PostMapping("/activities/{id}")
    public String update(@PathVariable long id, @ModelAttribute ActivityForm activityForm, BindingResult errors,
                         Principal principal, Model model) {
        activityService.requireOwner(principal.getName());
        activityService.detail(principal.getName(), id);
        activityService.validate(activityForm, errors);
        if (activityForm.getVersion() == null) errors.reject("missingVersion", "缺少版本信息，请返回刷新");
        if (errors.hasErrors()) {
            model.addAttribute("activityId", id);
            model.addAttribute("types", activityService.types());
            return "activities/form";
        }
        activityService.update(principal.getName(), id, activityForm);
        return "redirect:/activities/" + id + "?updated";
    }
}
