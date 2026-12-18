package edu.campus.budget.notification;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications = notifications; }

    @GetMapping("/notifications")
    public String list(Principal principal, Model model) {
        model.addAttribute("notifications", notifications.list(principal.getName()));
        return "notifications/list";
    }

    @PostMapping("/notifications/{id}/read")
    public String markRead(@PathVariable long id, Principal principal) {
        notifications.markRead(principal.getName(), id);
        return "redirect:/notifications";
    }
}
