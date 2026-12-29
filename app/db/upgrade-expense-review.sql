-- 仅限原版 schema.sql 创建的旧库。先备份、停止服务并选择目标库。新库不运行此脚本。
-- 原约束名由 MySQL 自动生成，不依赖编号。仅迁移 VALID，重复执行不会重置已审核状态。
CREATE TABLE IF NOT EXISTS expense_review (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, expense_id BIGINT NOT NULL, round_no INT NOT NULL,
 submitted_by BIGINT NOT NULL, submitted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 expense_snapshot JSON NOT NULL, voucher_snapshot JSON NOT NULL,
 result VARCHAR(16) NOT NULL DEFAULT 'PENDING', reviewer_id BIGINT, opinion VARCHAR(1000), reviewed_at DATETIME,
 UNIQUE KEY uq_expense_round(expense_id,round_no),
 FOREIGN KEY(expense_id) REFERENCES expense(id), FOREIGN KEY(submitted_by) REFERENCES sys_user(id),
 FOREIGN KEY(reviewer_id) REFERENCES sys_user(id),
 CHECK (round_no > 0 AND JSON_LENGTH(voucher_snapshot)>0),
 CHECK ((result='PENDING' AND reviewer_id IS NULL AND reviewed_at IS NULL)
     OR (result IN ('APPROVED','RETURNED') AND reviewer_id IS NOT NULL AND reviewer_id<>submitted_by AND reviewed_at IS NOT NULL)),
 CHECK (result<>'RETURNED' OR (opinion IS NOT NULL AND CHAR_LENGTH(TRIM(opinion))>0))
) ENGINE=InnoDB;

SET @old_check = (SELECT tc.CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS tc
 JOIN information_schema.CHECK_CONSTRAINTS cc USING(CONSTRAINT_SCHEMA,CONSTRAINT_NAME)
 WHERE tc.TABLE_SCHEMA=DATABASE() AND tc.TABLE_NAME='expense' AND cc.CHECK_CLAUSE LIKE '%VALID%' LIMIT 1);
SET @ddl = IF(@old_check IS NULL,'SELECT 1',
 CONCAT('ALTER TABLE expense DROP CHECK `', @old_check, '`, ALTER COLUMN status SET DEFAULT ''DRAFT'''));
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

START TRANSACTION;
UPDATE expense e JOIN activity a ON a.id=e.activity_id
 SET e.status=IF(a.status IN ('ARCHIVED','SETTLEMENT_PENDING'),'APPROVED','DRAFT'),
     e.version=e.version+1
 WHERE e.status='VALID';
INSERT INTO sys_role(code,name) VALUES ('MEMBER','普通成员') ON DUPLICATE KEY UPDATE name='普通成员';
COMMIT;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='expense' AND CONSTRAINT_NAME='chk_expense_state'),
 'SELECT 1', 'ALTER TABLE expense ADD CONSTRAINT chk_expense_state CHECK(status IN (''DRAFT'',''PENDING'',''APPROVED'',''RETURNED'',''VOID''))');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
