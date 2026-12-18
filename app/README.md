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

打开 [本地首页](http://localhost:8080/)，应看到数据库中的「校园摄影展」。MySQL 账号和密码从环境变量读取。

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
