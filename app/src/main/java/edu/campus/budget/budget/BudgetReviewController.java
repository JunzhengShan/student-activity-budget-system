package edu.campus.budget.budget;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class BudgetReviewController {
    private final BudgetReviewService reviews;
    public BudgetReviewController(BudgetReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/reviews/budgets")
    public String pending(Principal principal, Model model) {
        model.addAttribute("budgets", reviews.pending(principal.getName()));
        return "budgets/reviews";
    }

    @PostMapping("/reviews/activities/{activityId}/budgets/{budgetId}")
    public String review(@PathVariable long activityId, @PathVariable long budgetId,
                         @RequestParam String result, @RequestParam(defaultValue="") String opinion,
                         Principal principal, RedirectAttributes redirect) {
        try {
            reviews.review(principal.getName(), activityId, budgetId, result, opinion);
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() != 400) throw ex;
            redirect.addFlashAttribute("reviewError", ex.getReason());
            redirect.addFlashAttribute("reviewOpinion", opinion);
            return "redirect:/activities/" + activityId + "/budgets/" + budgetId + "#review";
        }
        return "redirect:/reviews/budgets?reviewed";
    }

}
