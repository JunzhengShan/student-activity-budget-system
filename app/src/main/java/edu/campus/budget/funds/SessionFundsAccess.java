package edu.campus.budget.funds;

import edu.campus.budget.security.UserAccountMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class SessionFundsAccess implements FundsAccess {
    private final UserAccountMapper users;

    SessionFundsAccess(UserAccountMapper users) {
        this.users = users;
    }

    @Override
    public Actor current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        var account = users.findByUsername(auth.getName());
        if (account == null || !account.enabled()) return null;
        var roles = users.findRoleCodes(account.id());
        boolean reviewer = roles.contains("REVIEWER");
        if (roles.contains("MEMBER") || (!reviewer && !roles.contains("OWNER")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前账号没有经费操作权限");
        return new Actor(account.id(), reviewer);
    }
}
