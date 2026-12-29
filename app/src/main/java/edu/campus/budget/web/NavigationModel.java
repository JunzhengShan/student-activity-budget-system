package edu.campus.budget.web;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import edu.campus.budget.security.UserAccountMapper;
import edu.campus.budget.notification.NotificationService;
import edu.campus.budget.budget.BudgetReviewService;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class NavigationModel {
    private final BudgetReviewService reviews;
    private final UserAccountMapper accounts;
    private final NotificationService notifications;
    public NavigationModel(BudgetReviewService reviews, UserAccountMapper accounts, NotificationService notifications) {
        this.reviews = reviews;
        this.accounts = accounts;
        this.notifications = notifications;
    }

    @ModelAttribute("displayName")
    public String displayName(Principal principal,HttpServletRequest request) {
        if (principal==null || request.getServletPath().startsWith("/api/")) return "";
        String name=accounts.displayName(principal.getName());
        return name==null || name.isBlank() ? principal.getName() : name;
    }

    @ModelAttribute("unreadCount")
    public int unreadCount(Principal principal,HttpServletRequest request) {
        return principal==null || memberOnly(request) || request.getServletPath().startsWith("/api/")
            ? 0 : notifications.unreadCount(principal.getName());
    }

    @ModelAttribute("navSection")
    public String section(HttpServletRequest request) {
        String path=currentPath(request);
        String view=request.getParameter("view");
        if (path.equals("/admin")) return view==null ? "accounts" : view;
        if (path.equals("/")) return view==null ? "home" : view;
        if (path.startsWith("/funds")) {
            String tab=request.getParameter("tab");
            if ("settle".equals(tab)) return "settle";
            if ("chart".equals(tab) || "history".equals(tab)) return "chart";
            return "funds";
        }
        if (path.startsWith("/activities")) return "activities";
        if (path.startsWith("/reviews")) return "review";
        return "messages";
    }

    @ModelAttribute("sessionName")
    public String sessionName(Principal principal) {
        return principal == null ? "" : principal.getName();
    }

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
    @ModelAttribute("memberOnly")
    public boolean memberOnly(HttpServletRequest request) {
        return request.isUserInRole("MEMBER");
    }

    @ModelAttribute("showFundsNav")
    public boolean showFundsNav(HttpServletRequest request) {
        return request.isUserInRole("OWNER") || request.isUserInRole("REVIEWER");
    }

    @ModelAttribute("showAdminNav")
    public boolean showAdminNav(HttpServletRequest request) {
        return request.isUserInRole("ADMIN");
    }

    @ModelAttribute("showReviewNav")
    public boolean showReviewNav(Principal principal, HttpServletRequest request) {
        return !request.isUserInRole("MEMBER") && principal != null && reviews.isReviewer(principal.getName());
    }
}
