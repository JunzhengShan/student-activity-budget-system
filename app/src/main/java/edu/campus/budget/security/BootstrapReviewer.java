package edu.campus.budget.security;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Explicit local demo setup; no default credentials or modification of existing accounts. */
@Component
@Profile("bootstrap-reviewer")
public class BootstrapReviewer implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final Environment env;
    public BootstrapReviewer(JdbcTemplate jdbc, PasswordEncoder encoder, Environment env) {
        this.jdbc = jdbc; this.encoder = encoder; this.env = env;
    }
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String username = env.getProperty("BOOTSTRAP_REVIEWER_USERNAME", "").trim();
        String password = env.getProperty("BOOTSTRAP_REVIEWER_PASSWORD", "");
        String organizationId = env.getProperty("BOOTSTRAP_REVIEWER_ORGANIZATION_ID", "");
        if (!username.matches("[A-Za-z0-9_.-]{3,40}") || password.length()<8
                || !organizationId.matches("[1-9][0-9]{0,17}"))
            throw new IllegalStateException("初始化审核账号需要合法用户名、至少8位密码和组织编号");
        long orgId = Long.parseLong(organizationId);
        Integer organizations = jdbc.queryForObject(
                "SELECT COUNT(*) FROM organization WHERE id=? AND enabled=TRUE", Integer.class, orgId);
        Integer roles = jdbc.queryForObject("SELECT COUNT(*) FROM sys_role WHERE code='REVIEWER'", Integer.class);
        if (organizations == null || organizations != 1 || roles == null || roles != 1)
            throw new IllegalStateException("初始化前必须存在启用的组织和审核人员角色");
        jdbc.update("INSERT INTO sys_user(username,password_hash,real_name) VALUES (?,?,?)",
                username, encoder.encode(password), username);
        jdbc.update("""
            INSERT INTO sys_user_role(user_id,role_id)
            SELECT u.id,r.id FROM sys_user u JOIN sys_role r ON r.code='REVIEWER' WHERE u.username=?
            """, username);
        jdbc.update("INSERT INTO review_scope(reviewer_id,organization_id) SELECT id,? FROM sys_user WHERE username=?",
                orgId, username);
    }
}
