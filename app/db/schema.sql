CREATE DATABASE IF NOT EXISTS student_activity_budget CHARACTER SET utf8mb4;
USE student_activity_budget;

CREATE TABLE IF NOT EXISTS organization (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL
);

CREATE TABLE IF NOT EXISTS activity (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    CONSTRAINT fk_activity_organization FOREIGN KEY (organization_id) REFERENCES organization (id)
);
