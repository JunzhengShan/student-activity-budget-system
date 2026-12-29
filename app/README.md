# 校园活动经费管理系统

适用于 Windows、JDK 17 或以上版本、MySQL 8.0.16 或以上版本。登录时填写管理员开通的账号与密码，系统根据账号分配访问权限。系统不预置用户、组织、活动或收支记录。

## 1. 初始化新数据库

使用空库 student_activity_budget。请先确认该库名没有被旧项目占用。使用有建库权限的 MySQL 账号，在本目录打开终端进入客户端，按本机配置调整端口。

```powershell
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4
```

在 MySQL 客户端依次执行以下语句。请先把密码占位文字换成自己的数据库密码。若本机已有 budget_app 账号，跳过创建用户语句并使用该账号已有的密码。

```sql
SOURCE db/schema.sql
SOURCE db/seed.sql
CREATE USER 'budget_app'@'localhost' IDENTIFIED BY '请替换成自己的数据库密码';
GRANT SELECT, INSERT, UPDATE, DELETE ON student_activity_budget.* TO 'budget_app'@'localhost';
EXIT
```

已有正式库只需连接已有数据库。迁移旧版结构前先备份数据库与凭证目录，核对 db/upgrade-expense-review.sql 的适用条件。全新安装请跳过升级脚本。

## 2. 首次开通管理员

双击「首次创建管理员.cmd」，填写 MySQL 端口和 budget_app 的数据库密码，再设置管理员账号与独立的登录密码。账号长度为 3 至 40 位，支持英文字母、数字、下划线、点和短横线。密码长度为 12 至 64 位，最多 72 个 UTF-8 字节。输入密码时屏幕不会显示字符。

保持启动窗口开启。服务启动后打开 [登录页](http://127.0.0.1:8088/login)，使用刚创建的管理员账号登录。若系统已有管理员，请使用「启动系统.cmd」。

## 3. 日常使用

双击「启动系统.cmd」启动服务。按 Ctrl+C 停止。系统默认仅允许本机访问。

1. 管理员在组织管理中创建组织，在基础数据中核对活动类型和支出类别，再到账号管理开通负责人、审核员和普通成员，为审核员设置审核范围。
2. 负责人登记活动并提交预算，预算通过后录入支出和凭证，提交审核。
3. 审核员核对凭证。退回后由负责人更正重提，通过后计入实支。活动结束后提交结算并归档。
4. 普通成员只读本组织已批准的活动、预算和已公示结算信息。

## 配置与备份

启动脚本支持 DB_URL、DB_USER、DB_PASSWORD、SERVER_PORT、FUNDS_STORAGE 环境变量。默认数据库连接为 jdbc:mysql://127.0.0.1:3306/student_activity_budget。凭证默认保存在当前用户主目录下的 .student-budget/official-vouchers。请将凭证目录与数据库一并备份。不得将密码或凭证文件存入源码仓库。

## 源码与构建

本目录为仓库中的 app 目录。后端使用 Java 17、Spring Boot、Spring Security、MyBatis 和 Spring JDBC，页面使用 Thymeleaf、CSS 和 JavaScript。表结构及业务约束见 [数据库结构说明](db/数据库结构说明.md)。

在本目录执行 .\mvnw.cmd package 即可测试和构建。启动脚本也会自动构建，首次构建需要联网下载依赖。若已安装 Maven，可直接使用 mvn package。在其他操作系统上，配置好 DB_USER、DB_PASSWORD 和 DB_URL 后使用 java -jar target/student-activity-budget-system-0.0.1-SNAPSHOT.jar --server.port=8088 启动。仅首次创建管理员时，额外设置 BOOTSTRAP_ADMIN_USERNAME 和 BOOTSTRAP_ADMIN_PASSWORD 并传入 --spring.profiles.active=bootstrap-admin，完成后清除这两个变量并以普通模式启动。
