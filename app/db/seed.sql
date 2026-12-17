USE student_activity_budget;

-- 基础数据；不包含默认密码或可登录的演示账号。
INSERT INTO sys_role (code, name) VALUES
    ('OWNER', '学生组织负责人'), ('REVIEWER', '经费审核人员'), ('ADMIN', '系统管理员')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO expense_category (name) VALUES ('场地'), ('物资'), ('宣传'), ('交通')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO activity_type (name) VALUES ('展览')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO organization (id, name) VALUES (1, '摄影协会')
ON DUPLICATE KEY UPDATE id = organization.id;

INSERT INTO activity (id, organization_id, name) VALUES (1, 1, '校园摄影展')
ON DUPLICATE KEY UPDATE id = activity.id;
