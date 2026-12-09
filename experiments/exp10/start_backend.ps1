param([string]$Root = 'D:\deepseek harness workspace\AI_Request_check')
$ErrorActionPreference = 'Continue'
$envFile = Join-Path $Root 'backend\.env.local'
if (Test-Path -LiteralPath $envFile) {
  Get-Content -LiteralPath $envFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith('#') -and $line.Contains('=')) {
      $pair = $line.Split('=', 2)
      [Environment]::SetEnvironmentVariable($pair[0].Trim(), $pair[1].Trim())
    }
  }
}
Set-Location (Join-Path $Root 'backend')
& 'D:\JAVA\bin\java.exe' -jar 'target\ambiguity-reviewer-0.0.1-SNAPSHOT.jar' *> (Join-Path $Root 'experiments\exp10\backend.log')
