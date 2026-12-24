package edu.campus.budget.security;

import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Explicit setup for the local sample database and the separate admin bootstrap. */
@Component
@Profile({"funds-demo","bootstrap-admin"})
class LocalAccounts implements ApplicationRunner {
    static final String SAMPLE_PASSWORD = "Campus@2026!";
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final Environment env;

    LocalAccounts(JdbcTemplate db, PasswordEncoder encoder, Environment env) {
        this.db=db;
        this.encoder=encoder;
        this.env=env;
    }

    @Transactional
    @Override public void run(ApplicationArguments args) {
        if (env.matchesProfiles("bootstrap-admin")) {
            createAdmin(env.getRequiredProperty("BOOTSTRAP_ADMIN_USERNAME"),
                env.getRequiredProperty("BOOTSTRAP_ADMIN_PASSWORD"));
            return;
        }
        if (!env.getProperty("campus.demo.setup", Boolean.class, false)) return;
        if (!"127.0.0.1".equals(env.getProperty("server.address")))
            throw new IllegalStateException("演示账号只允许在本机启用");
        String database=db.queryForObject("SELECT DATABASE()",String.class);
        if (!List.of("student_activity_budget_integration","student_activity_budget_check").contains(database))
            throw new IllegalStateException("演示账号仅允许在本机联调库初始化");
        if (db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username='demo_admin'",Integer.class)==0)
            createAdmin("demo_admin",SAMPLE_PASSWORD);
        for (String name : List.of("photo","reviewer","music","music_reviewer","admin")) {
            String username="demo_"+name;
            String hash=db.queryForObject("SELECT password_hash FROM sys_user WHERE username=? FOR UPDATE",
                String.class,username);
            // Only migrate the original generated credentials when supplied by the local upgrade.
            String previous=env.getProperty("LEGACY_DEMO_"+name.toUpperCase(java.util.Locale.ROOT));
            if ("!".equals(hash) || (previous!=null && encoder.matches(previous,hash)))
                db.update("UPDATE sys_user SET password_hash=? WHERE username=?",encoder.encode(SAMPLE_PASSWORD),username);
        }
    }

    private void createAdmin(String name,String password) {
        if (!name.matches("[A-Za-z0-9_.-]{3,40}") || password.length()<12 || password.length()>64)
            throw new IllegalStateException("管理员账号格式不合法或密码长度不在 12 到 64 位之间");
        db.update("INSERT INTO sys_user(username,real_name,password_hash) VALUES(?,?,?)",name,"系统管理员",encoder.encode(password));
        int created=db.update("""
            INSERT INTO sys_user_role(user_id,role_id)
            SELECT u.id,r.id FROM sys_user u JOIN sys_role r ON r.code='ADMIN' WHERE u.username=?
            """,name);
        if (created!=1) throw new IllegalStateException("请先初始化角色");
    }
}
