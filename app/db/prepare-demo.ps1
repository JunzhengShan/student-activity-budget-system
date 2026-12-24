# Generate the local demo initializer from the exact shared schema and seed.
$ErrorActionPreference = 'Stop'
$target = Join-Path (Split-Path $PSScriptRoot) 'target'
[void][IO.Directory]::CreateDirectory($target)
$sql = foreach ($script in 'schema.sql','seed.sql') {
    $source = Get-Content -LiteralPath (Join-Path $PSScriptRoot $script) -Raw -Encoding UTF8
    if ($source -notmatch 'USE student_activity_budget;') { throw "Check database selection in $script" }
    $source.Replace('student_activity_budget','student_activity_budget_integration')
}
$sql += Get-Content -LiteralPath (Join-Path $PSScriptRoot 'funds-demo.sql') -Raw -Encoding UTF8
[IO.File]::WriteAllText((Join-Path $target 'init-funds-demo.sql'), ($sql -join [Environment]::NewLine), [Text.UTF8Encoding]::new($false))
Write-Host 'Ready: target/init-funds-demo.sql'
