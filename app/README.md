# 高校学生组织活动预算与经费执行管理系统

项目以成员 A 的 `feature/member-a`（2df2471）为基础，统一使用 Spring Security 登录、Thymeleaf 页面、MyBatis 与 Spring JDBC、MySQL 的 18 张共享表。所有用户登录同一服务。源码位于仓库的 `app` 目录，以下命令都在该目录或整合包解压目录执行。

## 在本机演示

本机已初始化 `student_activity_budget_integration`。启动脚本会在本机自动启动已配置的 3307 项目实例。双击「启动系统.cmd」，再打开 [登录页](http://127.0.0.1:8080/login)。如果系统已运行，直接打开登录页即可。在登录页选择演示身份即可自动填写账号和密码。5 个样例账号的初始密码均为 `Campus@2026!`。此选项仅在本机演示环境启用。

[首次在其他电脑部署演示库、操作步骤和测试说明](FUNDS.md)

## 正常部署

使用 JDK 17 或以上版本与 MySQL 8.0.16 或以上版本。正常部署使用 `student_activity_budget`，不激活演示配置。数据库凭据由环境变量提供，上传目录通过 `FUNDS_STORAGE` 配置，默认位于当前用户主目录的 `.student-budget/vouchers`。备份数据库时同时备份凭证目录。应用需对其有读写权限。

## 第一次初始化数据库

数据库结构由 `db/schema.sql` 统一维护，`db/seed.sql` 只提供基础类别及演示活动，不包含可登录账号。团队成员使用各自的 MySQL 端口和账号，并以相同版本的脚本初始化。活动、预算、支出和结算的状态及跨模块约束在 `db/数据库结构说明.md` 中说明。

**注意：**此脚本用于空数据库初始化。若已有旧版 `student_activity_budget`，`CREATE TABLE IF NOT EXISTS` 不会修改旧表；不要直接运行并以为已完成升级。先备份并编写、验证迁移脚本，或使用新的空测试实例。不要将数据库密码提交到仓库。

用本机 MySQL 管理账号登录。以下命令以默认端口 3306 为例。

```powershell
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4
```

在 MySQL 客户端执行脚本及建账号命令。将示例密码换成本机密码。

```sql
SOURCE db/schema.sql
SOURCE db/seed.sql
CREATE USER 'budget_app'@'localhost' IDENTIFIED BY '换成自己的密码';
GRANT SELECT, INSERT, UPDATE, DELETE ON student_activity_budget.* TO 'budget_app'@'localhost';
EXIT
```

## 数据源与启动

在同一个 PowerShell 窗口设置数据源，然后启动应用。MySQL 使用其他端口时，修改 JDBC 地址。

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/student_activity_budget'
$env:DB_USER = 'budget_app'
$dbPassword = Read-Host 'MySQL 密码' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $dbPassword).Password
.\mvnw.cmd spring-boot:run
```

打开 [本地首页](http://localhost:8080/) 后会跳转登录页。MySQL 账号和密码从环境变量读取；以下账号初始化完成后，登录可看到本组织的活动。


### 首次创建系统管理员

在已设置数据源的同一 PowerShell 窗口，先停止普通启动的服务。只在首次创建管理员时临时启用 `bootstrap-admin`。管理员密码长度为 12 到 64 位，使用英文字母、数字和符号。已存在的同名账号不会被覆盖。

```powershell
$env:BOOTSTRAP_ADMIN_USERNAME = 'campus_admin'
$pass = Read-Host '管理员密码' -AsSecureString
$env:BOOTSTRAP_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $pass).Password
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=bootstrap-admin' '-Dspring-boot.run.arguments=--server.address=127.0.0.1'
```

等待启动完成并确认没有初始化错误。按 Ctrl+C 停止应用，清除初始化参数，再正常启动。

```powershell
Remove-Item Env:BOOTSTRAP_ADMIN_USERNAME, Env:BOOTSTRAP_ADMIN_PASSWORD
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--server.address=127.0.0.1'
```

整合包也可直接执行 `java -jar campus-budget.jar --server.address=127.0.0.1`。首次创建管理员时在命令末尾添加 `--spring.profiles.active=bootstrap-admin`，之后移除。由管理员创建负责人、审核员，指定所属组织、审核范围并维护活动类型和支出类别。初始化示例活动需要负责人先编辑补齐信息。

## 启动本机已配置的 3307 实例

本段仅适用于本机。若启动脚本未能自动启动 3307 项目实例，在 PowerShell 执行以下命令。之后按前文的演示方式启动。

```powershell
Start-Process -FilePath 'E:\MySQL\bin\mysqld.exe' -WorkingDirectory 'E:\MySQL' -WindowStyle Hidden -ArgumentList @(
    '--no-defaults', '--basedir=E:\MySQL', '--datadir=E:\MySQL\student-budget-data',
    '--port=3307', '--bind-address=127.0.0.1', '--mysqlx=OFF'
)
```
