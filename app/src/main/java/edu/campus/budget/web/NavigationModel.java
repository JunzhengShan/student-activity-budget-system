package edu.campus.budget.web;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import edu.campus.budget.budget.BudgetReviewService;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class NavigationModel {
    private final BudgetReviewService reviews;
    public NavigationModel(BudgetReviewService reviews) { this.reviews = reviews; }

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
    @ModelAttribute("showReviewNav")
    public boolean showReviewNav(Principal principal) {
        return principal != null && reviews.isReviewer(principal.getName());
    }
}
