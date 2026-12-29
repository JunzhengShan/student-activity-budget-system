package edu.campus.budget.security;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("bootstrap-admin")
class BootstrapAdmin implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final Environment env;

    BootstrapAdmin(JdbcTemplate db, PasswordEncoder encoder, Environment env) {
        this.db=db;
        this.encoder=encoder;
        this.env=env;
    }

    @Transactional
    @Override public void run(ApplicationArguments args) {
        Integer existing=db.queryForObject("""
            SELECT COUNT(*) FROM sys_user_role ur
            JOIN sys_role r ON r.id=ur.role_id WHERE r.code='ADMIN'
            """, Integer.class);
        if (existing==null || existing!=0)
            throw new IllegalStateException("已存在管理员，请以普通模式启动。");
        String name=env.getRequiredProperty("BOOTSTRAP_ADMIN_USERNAME").trim();
        String password=env.getRequiredProperty("BOOTSTRAP_ADMIN_PASSWORD");
        if (password.isBlank() || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new IllegalStateException("管理员密码不能为空或超过 72 字节");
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
