package edu.campus.budget.security;

import org.springframework.stereotype.Controller;
import org.springframework.core.env.Environment;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LoginController {
    private final Environment environment;

    public LoginController(Environment environment) {
        this.environment = environment;
    }

    @GetMapping("/login")
    public String login(Model model) {
        if (environment.matchesProfiles("funds-demo") &&
                environment.getProperty("campus.demo.setup", Boolean.class, false) &&
                "127.0.0.1".equals(environment.getProperty("server.address"))) {
            model.addAttribute("demoPassword", LocalAccounts.SAMPLE_PASSWORD);
        }
        return "login";
    }
}
