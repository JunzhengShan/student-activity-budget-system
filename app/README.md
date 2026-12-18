# 本地运行

在仓库的 app 目录执行下列命令。项目使用 Java 17、Spring Boot、MyBatis 和 MySQL。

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

## 启动应用

在同一个 PowerShell 窗口设置数据源，然后启动应用。MySQL 使用其他端口时，修改 JDBC 地址。

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/student_activity_budget'
$env:DB_USER = 'budget_app'
$dbPassword = Read-Host 'MySQL 密码' -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $dbPassword).Password
.\mvnw.cmd spring-boot:run
```

打开 [本地首页](http://localhost:8080/) 后会跳转登录页。MySQL 账号和密码从环境变量读取；以下账号初始化完成后，登录可看到本组织的活动。

## 初始化本地测试负责人账号

此操作只用于本地开发。确认已在空数据库执行 schema.sql、seed.sql，且组织 1 为摄影协会。下面在 **同一 PowerShell 窗口**中、在 app 目录设置 MySQL 连接环境变量，再执行：

```powershell
$env:BOOTSTRAP_OWNER_USERNAME = 'owner_demo'
$env:BOOTSTRAP_OWNER_ORGANIZATION_ID = '1'
$demoPassword = Read-Host '设置负责人测试密码（至少8位）' -AsSecureString
$env:BOOTSTRAP_OWNER_PASSWORD = [System.Net.NetworkCredential]::new('', $demoPassword).Password
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--spring.profiles.active=bootstrap --server.address=127.0.0.1'
```

等应用显示 Started 后按 Ctrl+C 停止，然后在当前窗口清除初始化用的环境变量，再正常启动：

```powershell
Remove-Item Env:BOOTSTRAP_OWNER_USERNAME, Env:BOOTSTRAP_OWNER_ORGANIZATION_ID, Env:BOOTSTRAP_OWNER_PASSWORD
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--server.address=127.0.0.1'
```

使用 owner_demo 和自行设置的测试密码登录。账号仅创建一次；同名账号存在时初始化会失败，不会重置密码。正常启动不启用 bootstrap；其他成员分别初始化自己的测试账号。请勿提交密码、将初始化环境变量写进仓库，或在共享／生产环境使用此开发流程。

当前已实现登录、退出、活动登记和查询，以及预算草稿、提交和审核。负责人可在活动详情中创建草稿、添加或修改分类明细；提交后锁定预算并向对应审核人员发送消息。审核人员可以通过、退回或驳回，处理结果记录在预算历史并通知申请人。消息中心可查看站内消息并标记已读。提交前必须补全活动信息，并为该组织配置至少一名启用的审核人员。

用户、角色、组织及审核范围的管理页面尚未实现。活动和预算的查询按负责人所属组织或审核范围过滤。负责人可在预算准备状态编辑活动，待审及后续状态不得编辑。活动类型须先有启用的基础数据。结算与预算预警消息由相关业务模块后续接入。

## 初始化本地测试审核人员

此操作仅用于本地开发，数据库需已完成初始化，组织 1 为摄影协会。先停止当前运行的应用并保留 MySQL 连接环境变量。在 app 目录执行：

```powershell
$env:BOOTSTRAP_REVIEWER_USERNAME = 'reviewer_demo'
$env:BOOTSTRAP_REVIEWER_ORGANIZATION_ID = '1'
$reviewPassword = Read-Host '设置审核人员测试密码（至少8位）' -AsSecureString
$env:BOOTSTRAP_REVIEWER_PASSWORD = [System.Net.NetworkCredential]::new('', $reviewPassword).Password
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--spring.profiles.active=bootstrap-reviewer --server.address=127.0.0.1'
```

初始化将创建新审核人员并给其分配组织 1 的审核范围，不修改已有账号。同名账号已存在时会失败，不会重置密码。确认启动后终端没有 ERROR，按 Ctrl+C 停止程序，清除环境变量并正常启动：

```powershell
Remove-Item Env:BOOTSTRAP_REVIEWER_USERNAME, Env:BOOTSTRAP_REVIEWER_ORGANIZATION_ID, Env:BOOTSTRAP_REVIEWER_PASSWORD
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--server.address=127.0.0.1'
```

使用 owner_demo 提交预算后，退出登录，使用 reviewer_demo 审核。退回和驳回必须填写意见；退回后负责人可创建新草稿，系统保留旧版并复制明细。初始化环境变量中的密码不要写入项目文件或提交到 GitHub；此流程不能用于共享或生产环境。

## 使用已配置的 3307 项目实例

如果使用项目专用实例，本机重启后可以执行以下命令启动 MySQL。数据目录是 `E:\MySQL\student-budget-data`。

```powershell
Start-Process -FilePath 'E:\MySQL\bin\mysqld.exe' -WorkingDirectory 'E:\MySQL' -WindowStyle Hidden -ArgumentList @(
    '--no-defaults', '--basedir=E:\MySQL', '--datadir=E:\MySQL\student-budget-data',
    '--port=3307', '--bind-address=127.0.0.1', '--mysqlx=OFF'
)
```

在 app 目录加载本机凭据并启动应用。凭据由 Windows 当前用户加密保存在本机。

```powershell
$dbCredential = Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'StudentActivityBudgetSystem\mysql-app.xml')
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3307/student_activity_budget'
$env:DB_USER = $dbCredential.UserName
$env:DB_PASSWORD = $dbCredential.GetNetworkCredential().Password
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.arguments=--server.address=127.0.0.1'
```
