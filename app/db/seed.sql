USE student_activity_budget;

-- 仅初始化角色、支出类别和活动类型。
INSERT INTO sys_role (code, name) VALUES
    ('MEMBER', '普通成员'), ('OWNER', '学生组织负责人'), ('REVIEWER', '经费审核人员'), ('ADMIN', '系统管理员')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO expense_category (name) VALUES ('场地'), ('物资'), ('宣传'), ('交通')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO activity_type (name) VALUES ('展览')
ON DUPLICATE KEY UPDATE name = VALUES(name);
