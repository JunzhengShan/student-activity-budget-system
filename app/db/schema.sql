-- 全新数据库初始化脚本；不会升级已有表。请勿对已有数据直接当作迁移脚本。
CREATE DATABASE IF NOT EXISTS student_activity_budget CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE student_activity_budget;

CREATE TABLE IF NOT EXISTS organization (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(100) NOT NULL UNIQUE,
 description VARCHAR(500), enabled BOOLEAN NOT NULL DEFAULT TRUE,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS sys_user (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, username VARCHAR(80) NOT NULL UNIQUE,
 password_hash VARCHAR(255) NOT NULL, real_name VARCHAR(80) NOT NULL,
 organization_id BIGINT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 FOREIGN KEY (organization_id) REFERENCES organization(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS sys_role (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, code VARCHAR(40) NOT NULL UNIQUE, name VARCHAR(80) NOT NULL
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS sys_user_role (
 user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, PRIMARY KEY(user_id,role_id),
 FOREIGN KEY(user_id) REFERENCES sys_user(id), FOREIGN KEY(role_id) REFERENCES sys_role(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS review_scope (
 reviewer_id BIGINT NOT NULL, organization_id BIGINT NOT NULL, PRIMARY KEY(reviewer_id,organization_id),
 FOREIGN KEY(reviewer_id) REFERENCES sys_user(id), FOREIGN KEY(organization_id) REFERENCES organization(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS activity_type (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(100) NOT NULL UNIQUE, enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS expense_category (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(100) NOT NULL UNIQUE, enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS activity (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, organization_id BIGINT NOT NULL, owner_id BIGINT,
 type_id BIGINT, name VARCHAR(150) NOT NULL, start_time DATETIME, end_time DATETIME,
 location VARCHAR(200), expected_people INT, description TEXT,
 status VARCHAR(32) NOT NULL DEFAULT 'BUDGET_PREPARATION',
 version INT NOT NULL DEFAULT 0,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 FOREIGN KEY(organization_id) REFERENCES organization(id), FOREIGN KEY(owner_id) REFERENCES sys_user(id),
 FOREIGN KEY(type_id) REFERENCES activity_type(id),
 CHECK (expected_people IS NULL OR expected_people >= 0),
 CHECK (start_time IS NULL OR end_time IS NULL OR end_time >= start_time)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS budget_application (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, activity_id BIGINT NOT NULL, version_no INT NOT NULL,
 total_amount DECIMAL(12,2) NOT NULL DEFAULT 0, description TEXT,
 status VARCHAR(32) NOT NULL DEFAULT 'DRAFT', submitted_by BIGINT, submitted_at DATETIME,
 version INT NOT NULL DEFAULT 0,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE KEY uq_budget_activity_version(activity_id,version_no),
 UNIQUE KEY uq_budget_id_activity(id,activity_id),
 FOREIGN KEY(activity_id) REFERENCES activity(id), FOREIGN KEY(submitted_by) REFERENCES sys_user(id),
 CHECK (version_no > 0), CHECK (total_amount >= 0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS budget_item (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, budget_application_id BIGINT NOT NULL,
 category_id BIGINT NOT NULL, purpose VARCHAR(500) NOT NULL, quantity DECIMAL(10,2) NOT NULL,
 unit_price DECIMAL(12,2) NOT NULL, amount DECIMAL(12,2) NOT NULL,
 FOREIGN KEY(budget_application_id) REFERENCES budget_application(id),
 FOREIGN KEY(category_id) REFERENCES expense_category(id),
 CHECK(quantity > 0), CHECK(unit_price >= 0), CHECK(amount >= 0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS budget_review (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, budget_application_id BIGINT NOT NULL UNIQUE,
 reviewer_id BIGINT NOT NULL, result VARCHAR(24) NOT NULL, opinion TEXT, reviewed_at DATETIME NOT NULL,
 FOREIGN KEY(budget_application_id) REFERENCES budget_application(id), FOREIGN KEY(reviewer_id) REFERENCES sys_user(id),
 CHECK(result IN ('APPROVED','RETURNED','REJECTED'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS expense (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, activity_id BIGINT NOT NULL, approved_budget_id BIGINT NOT NULL,
 category_id BIGINT NOT NULL, amount DECIMAL(12,2) NOT NULL, expense_date DATE NOT NULL,
 purpose VARCHAR(500) NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'DRAFT', created_by BIGINT NOT NULL,
 version INT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 FOREIGN KEY(activity_id) REFERENCES activity(id),
 FOREIGN KEY(approved_budget_id,activity_id) REFERENCES budget_application(id,activity_id),
 FOREIGN KEY(category_id) REFERENCES expense_category(id), FOREIGN KEY(created_by) REFERENCES sys_user(id),
 CHECK(amount > 0), CONSTRAINT chk_expense_state CHECK(status IN ('DRAFT','PENDING','APPROVED','RETURNED','VOID'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS expense_attachment (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, expense_id BIGINT NOT NULL, original_name VARCHAR(255) NOT NULL,
 storage_key VARCHAR(255) NOT NULL UNIQUE, mime_type VARCHAR(120), file_size BIGINT NOT NULL,
 uploaded_by BIGINT NOT NULL, uploaded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(expense_id) REFERENCES expense(id), FOREIGN KEY(uploaded_by) REFERENCES sys_user(id),
 CHECK(file_size >= 0)
) ENGINE=InnoDB;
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
CREATE TABLE IF NOT EXISTS settlement_application (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, activity_id BIGINT NOT NULL, version_no INT NOT NULL,
 approved_amount DECIMAL(12,2) NOT NULL, actual_amount DECIMAL(12,2) NOT NULL,
 variance DECIMAL(12,2) NOT NULL, description TEXT, overrun_reason TEXT,
 status VARCHAR(32) NOT NULL DEFAULT 'DRAFT', submitted_by BIGINT, submitted_at DATETIME,
 version INT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 UNIQUE KEY uq_settlement_activity_version(activity_id,version_no),
 FOREIGN KEY(activity_id) REFERENCES activity(id), FOREIGN KEY(submitted_by) REFERENCES sys_user(id),
 CHECK(version_no > 0), CHECK(approved_amount >= 0), CHECK(actual_amount >= 0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS settlement_review (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, settlement_application_id BIGINT NOT NULL UNIQUE,
 reviewer_id BIGINT NOT NULL, result VARCHAR(24) NOT NULL, opinion TEXT, reviewed_at DATETIME NOT NULL,
 FOREIGN KEY(settlement_application_id) REFERENCES settlement_application(id),
 FOREIGN KEY(reviewer_id) REFERENCES sys_user(id), CHECK(result IN ('APPROVED','RETURNED'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS settlement_expense_snapshot (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, settlement_application_id BIGINT NOT NULL, expense_id BIGINT NOT NULL,
 amount DECIMAL(12,2) NOT NULL, category_name VARCHAR(100) NOT NULL, purpose VARCHAR(500) NOT NULL,
 expense_date DATE NOT NULL, voucher_snapshot JSON NOT NULL,
 UNIQUE KEY uq_settlement_expense(settlement_application_id,expense_id),
 FOREIGN KEY(settlement_application_id) REFERENCES settlement_application(id), FOREIGN KEY(expense_id) REFERENCES expense(id),
 CHECK(amount > 0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS notification (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, recipient_id BIGINT NOT NULL, activity_id BIGINT,
 type VARCHAR(50) NOT NULL, content VARCHAR(1000) NOT NULL, is_read BOOLEAN NOT NULL DEFAULT FALSE,
 dedup_key VARCHAR(200), created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY uq_notification_recipient_dedup(recipient_id,dedup_key),
 KEY idx_notification_recipient_read(recipient_id,is_read,created_at),
 FOREIGN KEY(recipient_id) REFERENCES sys_user(id), FOREIGN KEY(activity_id) REFERENCES activity(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS operation_log (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, operator_id BIGINT NOT NULL, business_type VARCHAR(50) NOT NULL,
 record_id BIGINT NOT NULL, action VARCHAR(40) NOT NULL, before_data JSON, after_data JSON,
 reason TEXT, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 KEY idx_operation_business(business_type,record_id,created_at),
 FOREIGN KEY(operator_id) REFERENCES sys_user(id)
) ENGINE=InnoDB;
