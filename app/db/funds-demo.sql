-- 仅补充独立演示库的数据。表结构和基础字典由 schema.sql、seed.sql 统一提供。
USE student_activity_budget_integration;
START TRANSACTION;
INSERT INTO organization (id,name) VALUES (2,'音乐社');
-- 密码占位符不可登录，首次运行本地脚本后由 Spring Security 编码随机密码。
INSERT INTO sys_user (id,username,password_hash,real_name,organization_id) VALUES
 (1,'demo_photo','!','林同学',1),(2,'demo_reviewer','!','周老师',NULL),
 (3,'demo_music','!','许同学',2),(4,'demo_music_reviewer','!','李老师',NULL);
INSERT INTO sys_user_role (user_id,role_id)
 SELECT u.id,r.id FROM sys_user u JOIN sys_role r
 ON r.code=IF(u.organization_id IS NULL,'REVIEWER','OWNER') WHERE u.id IN (1,2,3,4);
INSERT INTO review_scope (reviewer_id,organization_id) VALUES (2,1),(4,2);
INSERT INTO activity_type (name) VALUES ('音乐会'),('实践活动');
SET @show=(SELECT id FROM activity_type WHERE name='展览');
SET @venue=(SELECT id FROM expense_category WHERE name='场地');
SET @supplies=(SELECT id FROM expense_category WHERE name='物资');
SET @ads=(SELECT id FROM expense_category WHERE name='宣传');

-- 补齐 A 组 seed.sql 中的示例活动，再模拟审批通过后的数据。
UPDATE activity SET owner_id=1,type_id=@show,start_time='2026-12-01',end_time='2026-12-04 18:00:00',
 location='学生活动中心',expected_people=120,status='EXECUTING',version=version+1
 WHERE id=1 AND status='BUDGET_PREPARATION' AND owner_id IS NULL;
INSERT INTO activity (id,organization_id,owner_id,type_id,name,start_time,end_time,status,location,expected_people) VALUES
 (2,1,1,@show,'上届校园摄影展','2025-12-01','2025-12-04 18:00:00','ARCHIVED','学生活动中心',100),
 (3,2,3,(SELECT id FROM activity_type WHERE name='音乐会'),'冬季音乐会','2026-12-02','2026-12-06 18:00:00','EXECUTING','礼堂',300),
 (4,1,1,(SELECT id FROM activity_type WHERE name='实践活动'),'校园采风','2026-12-01','2026-12-05 18:00:00','EXECUTING','校园',20);

-- 预算编号与活动编号故意不同，检验 B 组按通过的版本读取。
INSERT INTO budget_application (id,activity_id,version_no,total_amount,status,submitted_by,submitted_at) VALUES
 (10,1,1,1200,'RETURNED',1,'2026-11-20'),(11,1,2,1000,'APPROVED',1,'2026-11-22'),
 (12,2,1,900,'APPROVED',1,'2025-11-22'),(13,3,1,2000,'APPROVED',3,'2026-11-22'),
 (14,4,1,0,'APPROVED',1,'2026-11-22');
INSERT INTO budget_item (budget_application_id,category_id,purpose,quantity,unit_price,amount) VALUES
 (10,@supplies,'初版物料',1,1200,1200),(11,@ads,'宣传海报',10,20,200),
 (11,@supplies,'展板',10,60,600),(11,@venue,'场地',1,200,200),
 (12,@ads,'海报',10,20,200),(12,@supplies,'展板',10,70,700),
 (13,@venue,'礼堂',1,2000,2000),(14,@supplies,'自备器材',1,0,0);
INSERT INTO budget_review (budget_application_id,reviewer_id,result,opinion,reviewed_at)
 SELECT id,IF(activity_id=3,4,2),status,IF(status='RETURNED','请按类别细分','同意'),submitted_at+INTERVAL 1 DAY
 FROM budget_application WHERE id BETWEEN 10 AND 14;
INSERT INTO expense (id,activity_id,approved_budget_id,category_id,amount,expense_date,purpose,created_by)
 VALUES (1,2,12,@ads,180,'2025-12-01','宣传海报印刷',1),(2,2,12,@supplies,730,'2025-12-03','展板及相纸',1);
INSERT INTO settlement_application
 (id,activity_id,version_no,approved_amount,actual_amount,variance,description,overrun_reason,status,submitted_by,submitted_at)
 VALUES (1,2,1,900,910,10,'展览顺利结束，物料已核对。','临时增印照片。','APPROVED',1,'2025-12-05 09:00:00');
INSERT INTO settlement_review (settlement_application_id,reviewer_id,result,opinion,reviewed_at)
 VALUES (1,2,'APPROVED','核对无误。','2025-12-05 11:00:00');
-- 往届示例仅用于历史对比，不含真实票据。
INSERT INTO settlement_expense_snapshot
 (settlement_application_id,expense_id,amount,expense_date,category_name,purpose,voucher_snapshot)
 SELECT 1,e.id,e.amount,e.expense_date,c.name,e.purpose,JSON_ARRAY()
 FROM expense e JOIN expense_category c ON c.id=e.category_id WHERE e.activity_id=2;
COMMIT;
