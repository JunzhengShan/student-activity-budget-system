param([switch]$Initialize)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$jar = Join-Path $PSScriptRoot 'campus-budget.jar'
if (Test-Path -LiteralPath '.\pom.xml') {
    & .\mvnw.cmd package
    if ($LASTEXITCODE -ne 0) { throw '构建失败，请检查 JDK 和 Maven 依赖。' }
    $jar = Join-Path $PSScriptRoot 'target\student-activity-budget-system-0.0.1-SNAPSHOT.jar'
}
if (!(Test-Path -LiteralPath $jar)) { throw '未找到程序文件。' }
if (!$env:DB_URL) {
    $port = Read-Host '本机 MySQL 端口（直接回车使用 3306）'
    if (!$port) { $port = '3306' }
    if ($port -notmatch '^\d{1,5}$' -or [int]$port -gt 65535 -or [int]$port -lt 1) { throw '端口无效。' }
    $env:DB_URL = "jdbc:mysql://127.0.0.1:$port/student_activity_budget"
}
if (!$env:DB_USER) { $env:DB_USER = 'budget_app' }
if (!$env:SERVER_PORT) { $env:SERVER_PORT = '8088' }
function Read-BudgetSecret([string]$Prompt) {
    $secret = Read-Host $Prompt -AsSecureString
    return [System.Net.NetworkCredential]::new('', $secret).Password
}
if (!$env:DB_PASSWORD) { $env:DB_PASSWORD = Read-BudgetSecret "MySQL 账号 $env:DB_USER 的密码" }
$env:SPRING_PROFILES_ACTIVE = 'default'
if ($Initialize) {
    $env:BOOTSTRAP_ADMIN_USERNAME = Read-Host '设置首位系统管理员账号（3 至 40 位，可用英文字母、数字、下划线、点和短横线）'
    $env:BOOTSTRAP_ADMIN_PASSWORD = Read-BudgetSecret '设置管理员密码（12 至 64 位，最多 72 字节）'
    if ($env:BOOTSTRAP_ADMIN_PASSWORD -cne (Read-BudgetSecret '再次输入管理员密码')) { throw '两次密码不一致。' }
    $env:SPRING_PROFILES_ACTIVE = 'bootstrap-admin'
}
Write-Host "启动成功后请打开 http://127.0.0.1:$env:SERVER_PORT/login"
& java -jar $jar
exit $LASTEXITCODE
