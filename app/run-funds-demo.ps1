param([int]$Port = 0, [switch]$Accounts)
$ErrorActionPreference = 'Stop'
$credentialPath = Join-Path $env:LOCALAPPDATA 'StudentActivityBudgetSystem\mysql-app.xml'
$localInstance = Test-Path -LiteralPath $credentialPath
if (!$Port) { $Port = if ($localInstance) { 3307 } else { 3306 } }

# Sample credentials are used only by the local funds-demo profile.
if ($Accounts) {
    Write-Host 'Local demo accounts (initial password: Campus@2026!)'
    Write-Host 'Photography owner      demo_photo'
    Write-Host 'Photography reviewer   demo_reviewer'
    Write-Host 'Music owner            demo_music'
    Write-Host 'Music reviewer         demo_music_reviewer'
    Write-Host 'Administrator          demo_admin'
    return
}
function Test-CampusDatabasePort {
    $client = [System.Net.Sockets.TcpClient]::new()
    try { $client.Connect('127.0.0.1', $Port); return $true }
    catch { return $false }
    finally { $client.Dispose() }
}

# Only start the existing project-specific instance on its original machine.
if ($Port -eq 3307 -and $localInstance -and
    (Test-Path -LiteralPath 'E:\MySQL\bin\mysqld.exe') -and
    (Test-Path -LiteralPath 'E:\MySQL\student-budget-data\student_activity_budget_integration') -and
    !(Test-CampusDatabasePort)) {
    Write-Host 'Starting the project MySQL instance on 127.0.0.1:3307 ...'
    Start-Process -FilePath 'E:\MySQL\bin\mysqld.exe' -WorkingDirectory 'E:\MySQL' -WindowStyle Hidden -ArgumentList @(
        '--no-defaults', '--basedir=E:\MySQL', '--datadir=E:\MySQL\student-budget-data',
        '--port=3307', '--bind-address=127.0.0.1', '--mysqlx=OFF'
    )
    for ($attempt=0; $attempt -lt 10; $attempt++) {
        Start-Sleep -Seconds 1
        if (Test-CampusDatabasePort) { break }
    }
}
if (!(Test-CampusDatabasePort)) { throw "Start your local MySQL on port $Port first. See README.md." }

$previous = @($env:DB_USER, $env:DB_PASSWORD, $env:FUNDS_DB_PORT)
Push-Location -LiteralPath $PSScriptRoot
try {
    $env:FUNDS_DB_PORT = "$Port"
    if ($localInstance -and $Port -eq 3307) {
        $credential = Import-Clixml -LiteralPath $credentialPath
        $env:DB_USER = $credential.UserName
        $env:DB_PASSWORD = $credential.GetNetworkCredential().Password
    }
    if (!$env:DB_USER) { $env:DB_USER = 'budget_app' }
    if (!$env:DB_PASSWORD) {
        $password = Read-Host 'MySQL password for budget_app' -AsSecureString
        $env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', $password).Password
    }
    Write-Host 'Open http://127.0.0.1:8080/login after Spring Boot starts.'
    Write-Host 'Use .\run-funds-demo.ps1 -Accounts to display your local accounts.'
    if (Test-Path -LiteralPath '.\campus-budget.jar') {
        & java -jar .\campus-budget.jar '--spring.profiles.active=funds-demo' '--campus.demo.setup=true'
    } else {
        & .\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=funds-demo' '-Dspring-boot.run.arguments=--campus.demo.setup=true'
    }
    if ($LASTEXITCODE) { throw 'Startup failed. See the output above.' }
}
finally {
    $env:DB_USER, $env:DB_PASSWORD, $env:FUNDS_DB_PORT = $previous
    Pop-Location
}
