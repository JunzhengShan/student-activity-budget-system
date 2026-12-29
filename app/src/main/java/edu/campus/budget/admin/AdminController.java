package edu.campus.budget.admin;

import java.security.Principal;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin")
public class AdminController {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private static final List<String> TABLES = List.of("organization","activity_type","expense_category");

    public AdminController(JdbcTemplate db, PasswordEncoder encoder) {
        this.db=db;
        this.encoder=encoder;
    }

    private long admin(Principal principal) {
        var ids=db.queryForList("""
            SELECT u.id FROM sys_user u JOIN sys_user_role ur ON u.id=ur.user_id
            JOIN sys_role r ON r.id=ur.role_id WHERE u.username=? AND u.enabled=TRUE AND r.code='ADMIN'
            """,Long.class,principal.getName());
        if(ids.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"需要管理员权限");
        return ids.get(0);
    }

    @GetMapping
    public String page(Principal principal, Model model) {
        model.addAttribute("self",admin(principal));
        for(String table:TABLES)
            model.addAttribute(table,db.queryForList("SELECT id,name,enabled FROM "+table+" ORDER BY id"));
        var users=db.queryForList("""
            SELECT u.id,u.username,u.real_name,u.organization_id,u.enabled,r.code,r.name AS role_name,o.name AS org_name
            FROM sys_user u LEFT JOIN sys_user_role ur ON u.id=ur.user_id LEFT JOIN sys_role r ON r.id=ur.role_id
            LEFT JOIN organization o ON o.id=u.organization_id ORDER BY u.id
            """);
        var scopes=new java.util.HashMap<Long,java.util.List<Long>>();
        db.query("SELECT reviewer_id,organization_id FROM review_scope", (org.springframework.jdbc.core.RowCallbackHandler)
            rs -> scopes.computeIfAbsent(rs.getLong(1), k -> new java.util.ArrayList<>()).add(rs.getLong(2)));
        var orgs=db.query("SELECT id,name FROM organization ORDER BY id", rs -> {
            var names=new java.util.HashMap<Long,String>();
            while(rs.next()) names.put(rs.getLong(1),rs.getString(2));
            return names;
        });
        for(var u:users) {
            var ids=scopes.getOrDefault(((Number)u.get("id")).longValue(),List.of());
            u.put("scopes",ids);
            u.put("scopeNames",String.join("、", ids.stream().map(orgs::get).toList()));
        }
        model.addAttribute("users",users);
        return "admin";
    }

    private static void valid(boolean ok,String message) {
        if(!ok) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,message);
    }

    @PostMapping("/dictionary/{table}")
    @Transactional
    public String dictionary(Principal principal,@PathVariable String table,@RequestParam(required=false) Long id,
                             @RequestParam String name,@RequestParam(defaultValue="false") boolean enabled) {
        admin(principal);
        valid(TABLES.contains(table),"基础数据类型无效");
        valid(!name.isBlank() && name.strip().length()<=100,"请填写 100 字以内的名称");
        if(id==null) db.update("INSERT INTO "+table+"(name) VALUES(?)",name.strip());
        else db.update("UPDATE "+table+" SET name=?,enabled=? WHERE id=?",name.strip(),enabled,id);
        return "redirect:/admin?saved#dictionary";
    }

    private boolean activeOrg(Long id) {
        return id!=null && db.queryForObject("SELECT COUNT(*) FROM organization WHERE id=? AND enabled=TRUE",Integer.class,id)==1;
    }

    @PostMapping("/users")
    @Transactional
    public String save(Principal principal,@RequestParam(required=false) Long id,@RequestParam String username,
                       @RequestParam String realName,@RequestParam(defaultValue="") String password,
                       @RequestParam String role,@RequestParam(required=false) Long organizationId,
                       @RequestParam(required=false) List<Long> scope,@RequestParam(defaultValue="false") boolean enabled) {
        long self=admin(principal);
        valid(id==null || id!=self,"不能在此修改自己的管理员账号");
        valid(username.matches("[A-Za-z0-9_.-]{3,40}"),"账号须为 3 到 40 位英文字母、数字或 . _ -");
        valid(!realName.isBlank() && realName.length()<=80,"请填写姓名");
        valid(List.of("MEMBER","OWNER","REVIEWER","ADMIN").contains(role),"角色无效");
        boolean hasOrg=role.equals("OWNER") || role.equals("MEMBER"),reviewer=role.equals("REVIEWER");
        if(hasOrg && enabled) valid(activeOrg(organizationId),"请选择已启用的所属组织");
        if(reviewer && enabled) valid(scope!=null && !scope.isEmpty() && scope.stream().allMatch(this::activeOrg),"请选择有效的审核范围");
        if(id==null || !password.isEmpty())
            valid(password.length()>=10 && !password.isBlank() && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72,
                "密码至少 10 位，最多 72 字节");
        if(id==null) {
            db.update("INSERT INTO sys_user(username,real_name,password_hash,organization_id,enabled) VALUES(?,?,?,?,?)",
                username,realName.strip(),encoder.encode(password),hasOrg?organizationId:null,enabled);
            id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        } else {
            var existing=db.queryForList("SELECT username FROM sys_user WHERE id=? FOR UPDATE",String.class,id);
            valid(existing.size()==1 && username.equals(existing.get(0)),"账号不存在或已变更");
            valid(db.queryForObject("SELECT COUNT(*) FROM sys_user_role WHERE user_id=?",Integer.class,id)<=1,
                "此账号已分配多个角色，请保留现有权限");
            db.update("UPDATE sys_user SET real_name=?,organization_id=?,enabled=? WHERE id=?",realName.strip(),hasOrg?organizationId:null,enabled,id);
            if(!password.isEmpty()) db.update("UPDATE sys_user SET password_hash=? WHERE id=?",encoder.encode(password),id);
            db.update("DELETE FROM review_scope WHERE reviewer_id=?",id);
            db.update("DELETE FROM sys_user_role WHERE user_id=?",id);
        }
        valid(db.update("INSERT INTO sys_user_role(user_id,role_id) SELECT ?,id FROM sys_role WHERE code=?",id,role)==1,"角色尚未初始化");
        if(reviewer && scope!=null) for(long org:scope.stream().distinct().toList())
            db.update("INSERT INTO review_scope(reviewer_id,organization_id) VALUES(?,?)",id,org);
        return "redirect:/admin?saved";
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public String duplicate(RedirectAttributes flash) {
        flash.addFlashAttribute("problem","账号或名称已存在，请换一个名称。");
        return "redirect:/admin";
    }
}
