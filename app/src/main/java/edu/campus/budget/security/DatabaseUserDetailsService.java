package edu.campus.budget.security;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final UserAccountMapper mapper;

    public DatabaseUserDetailsService(UserAccountMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        UserAccount account = mapper.findByUsername(username);
        if (account == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        var codes = mapper.findRoleCodes(account.id());
        // MEMBER 是独立只读身份。旧数据若同时带有写角色，不叠加权限。
        String[] roles = codes.contains("MEMBER") ? new String[]{"MEMBER"} : codes.toArray(String[]::new);
        return User.withUsername(account.username())
                .password(account.passwordHash())
                .disabled(!account.enabled())
                .roles(roles)
                .build();
    }
}
