package edu.campus.budget.budget;

import edu.campus.budget.activity.ActivityService;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.validation.BindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class BudgetController {
    private final BudgetService budgets;
    private final ActivityService activities;
    private final BudgetReviewService reviews;

    public BudgetController(BudgetService budgets, ActivityService activities, BudgetReviewService reviews) {
        this.budgets = budgets;
        this.activities = activities;
        this.reviews = reviews;
    }

    @GetMapping("/activities/{activityId}/budgets")
    public String list(@PathVariable long activityId, Principal principal, Model model) {
        String user = principal.getName();
        model.addAttribute("activity", activities.detail(user, activityId));
        model.addAttribute("history", budgets.history(user, activityId));
        model.addAttribute("canEdit", activities.canEdit(user, activityId));
        return "budgets/list";
    }

    @PostMapping("/activities/{activityId}/budgets/draft")
    public String draft(@PathVariable long activityId, Principal principal) {
        return "redirect:/activities/" + activityId + "/budgets/" + budgets.createDraft(principal.getName(), activityId);
    }

    @GetMapping("/activities/{activityId}/budgets/{budgetId}")
    public String detail(@PathVariable long activityId, @PathVariable long budgetId, Principal principal, Model model) {
        String user = principal.getName();
        model.addAttribute("activity", activities.detail(user, activityId));
        model.addAttribute("budget", budgets.budget(user, activityId, budgetId));
        List<Map<String,Object>> history = budgets.history(user, activityId);
        model.addAttribute("latestVersion", !history.isEmpty()
                && ((Number) history.get(0).get("id")).longValue() == budgetId);
        model.addAttribute("items", budgets.items(user, activityId, budgetId));
        model.addAttribute("categories", budgets.categories());
        model.addAttribute("canEdit", activities.canEdit(user, activityId));
        model.addAttribute("canReview", reviews.canReview(user, activityId));
        if (!model.containsAttribute("itemForm")) model.addAttribute("itemForm", new BudgetItemForm());
        return "budgets/detail";
    }

    @PostMapping("/activities/{activityId}/budgets/{budgetId}/items")
    public String addItem(@PathVariable long activityId, @PathVariable long budgetId,
                          @ModelAttribute BudgetItemForm itemForm,
                          BindingResult binding, @RequestParam(defaultValue="") String description,
                          Principal principal, RedirectAttributes redirect) {
        return process("add", activityId, budgetId, itemForm, binding, description, principal, redirect);
    }

    @PostMapping("/activities/{activityId}/budgets/{budgetId}/items/{itemId}/delete")
    public String deleteItem(@PathVariable long activityId, @PathVariable long budgetId,
                             @PathVariable long itemId, Principal principal) {
        budgets.deleteItem(principal.getName(), activityId, budgetId, itemId);
        return "redirect:/activities/" + activityId + "/budgets/" + budgetId;
    }

    @PostMapping("/activities/{activityId}/budgets/{budgetId}/items/{itemId}/update")
    public String updateItem(@PathVariable long activityId, @PathVariable long budgetId, @PathVariable long itemId,
                             @ModelAttribute BudgetItemForm itemForm, BindingResult binding,
                             Principal principal, RedirectAttributes redirect) {
        String target = "redirect:/activities/" + activityId + "/budgets/" + budgetId;
        try {
            if (binding.hasErrors()) throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "数量或单价格式不正确");
            budgets.updateItem(principal.getName(), activityId, budgetId, itemId, itemForm);
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value()!=400 && ex.getStatusCode().value()!=409) throw ex;
            redirect.addFlashAttribute("editItemId", itemId);
            redirect.addFlashAttribute("editForm", itemForm);
            redirect.addFlashAttribute("editError", ex.getReason());
        }
        return target;
    }

    @PostMapping("/activities/{activityId}/budgets/{budgetId}/save")
    public String save(@PathVariable long activityId, @PathVariable long budgetId,
                       @ModelAttribute BudgetItemForm itemForm, BindingResult binding,
                       @RequestParam(defaultValue="") String description, Principal principal, RedirectAttributes redirect) {
        return process("save", activityId, budgetId, itemForm, binding, description, principal, redirect);
    }

    @PostMapping("/activities/{activityId}/budgets/{budgetId}/submit")
    public String submit(@PathVariable long activityId, @PathVariable long budgetId,
                         @ModelAttribute BudgetItemForm itemForm, BindingResult binding,
                         @RequestParam(defaultValue="") String description, Principal principal, RedirectAttributes redirect) {
        return process("submit", activityId, budgetId, itemForm, binding, description, principal, redirect);
    }

    private String process(String action, long activityId, long budgetId, BudgetItemForm form,
                           BindingResult binding, String description, Principal principal, RedirectAttributes redirect) {
        String target = "redirect:/activities/" + activityId + "/budgets/" + budgetId;
        try {
            if (binding.hasErrors()) throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "数量或单价格式不正确，请检查后重试");
            switch (action) {
                case "add" -> budgets.addItemAndSaveDescription(principal.getName(), activityId, budgetId, description, form);
                case "save" -> budgets.saveDraft(principal.getName(), activityId, budgetId, description, form);
                case "submit" -> budgets.submitDraft(principal.getName(), activityId, budgetId, description, form);
                default -> throw new IllegalStateException("Unknown budget action");
            }
            return target + ("save".equals(action) ? "?saved" : "submit".equals(action) ? "?submitted" : "");
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value()!=400 && ex.getStatusCode().value()!=409) throw ex;
            redirect.addFlashAttribute("itemForm", form);
            redirect.addFlashAttribute("org.springframework.validation.BindingResult.itemForm", binding);
            redirect.addFlashAttribute("draftDescription", description);
            redirect.addFlashAttribute("formError", ex.getReason());
            return target;
        }
    }

}
