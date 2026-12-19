#Requires -Version 5.1
<#
  停止由 启动项目.bat 启动的后端 / 前端。
  1. 读取 .runtime 里记录的 PID，结束对应的整个进程树（PowerShell → Maven → Java / npm → node）；
  2. 再检查 8080 / 5173 端口上属于本项目（命令行包含项目根目录）的监听进程并结束；
  3. 不会结束占用端口的无关程序。
  入口：双击 停止项目.bat
#>
$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue'
$root = $PSScriptRoot
$runtimeDir = Join-Path $root '.runtime'
$ports = @(8080, 5173)

function Get-PortOwner([int]$Port) {
  $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($conn) { return [int]$conn.OwningProcess }
  return 0
}
function Get-ProcessLabel([int]$ProcessId) {
  try {
    $p = Get-Process -Id $ProcessId -ErrorAction Stop
    return ($p.ProcessName + ' (PID ' + $ProcessId + ')')
  } catch { return ('PID ' + $ProcessId) }
}
# 命令行里有项目根目录，或父进程链里有（Spring Boot 的 Java 子进程只有临时 argfile，
# 但它的 Maven 父进程带有项目路径）。
function Test-ProjectProcess([int]$ProcessId) {
  $currentId = $ProcessId
  for ($depth = 0; $depth -lt 6 -and $currentId -gt 0; $depth++) {
    try {
      $info = Get-CimInstance -ClassName Win32_Process -Filter ('ProcessId = ' + $currentId) -ErrorAction SilentlyContinue
    } catch { return $false }
    if ($null -eq $info) { return $false }
    $text = [string]$info.CommandLine
    if (-not [string]::IsNullOrWhiteSpace($text) -and $text.IndexOf($root, [System.StringComparison]::OrdinalIgnoreCase) -ge 0) { return $true }
    $nextId = 0
    try { $nextId = [int]$info.ParentProcessId } catch { $nextId = 0 }
    if ($nextId -le 0 -or $nextId -eq $currentId) { break }
    $currentId = $nextId
  }
  return $false
}

$targets = New-Object System.Collections.ArrayList

function Add-Target([int]$ProcessId, [string]$Label) {
  if ($ProcessId -le 0) { return }
  foreach ($t in $targets) {
    if ($t.Id -eq $ProcessId) { return }
  }
  [void]$targets.Add([pscustomobject]@{ Id = $ProcessId; Label = $Label })
}

Write-Host ''
Write-Host '== 停止 AI 需求歧义审查器的后端与前端 ==' -ForegroundColor Cyan

# 1) 启动器记录过的 PID（结束整个进程树）
foreach ($name in @('backend', 'frontend')) {
  if ($name -eq 'backend') { $label = '后端' } else { $label = '前端' }
  $pidFile = Join-Path $runtimeDir ($name + '.pid')
  if (-not (Test-Path -LiteralPath $pidFile)) { continue }
  $raw = Get-Content -LiteralPath $pidFile -ErrorAction SilentlyContinue | Select-Object -First 1
  $procId = 0
  if ([int]::TryParse([string]$raw, [ref]$procId)) {
    $exists = $null -ne (Get-Process -Id $procId -ErrorAction SilentlyContinue)
    if ($exists -and (Test-ProjectProcess $procId)) {
      Add-Target $procId $label
    } elseif ($exists) {
      Write-Host ("跳过 PID {0}：它已经不是本项目的{1}进程。" -f $procId, $label) -ForegroundColor DarkYellow
    }
  }
  Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
}

# 2) 端口上属于本项目的监听进程（没有 PID 文件时也能停掉）
foreach ($port in $ports) {
  $owner = Get-PortOwner $port
  if ($owner -le 0) { continue }
  $already = $false
  foreach ($t in $targets) { if ($t.Id -eq $owner) { $already = $true } }
  if ($already) { continue }
  if (Test-ProjectProcess $owner) {
    Add-Target $owner ("端口 $port 上的项目进程")
  } else {
    Write-Host ("端口 {0} 被无关程序占用（{1}），未结束它。" -f $port, (Get-ProcessLabel $owner)) -ForegroundColor Yellow
  }
}

# 3) 结束进程树（/T 连同 Maven、Java、node 子进程一起）
if ($targets.Count -eq 0) {
  Write-Host '没有发现正在运行的项目服务。' -ForegroundColor Gray
}
foreach ($t in $targets) {
  if ($null -eq (Get-Process -Id $t.Id -ErrorAction SilentlyContinue)) { continue }
  & taskkill.exe /PID $t.Id /T /F 2>&1 | Out-Null
  $stillThere = $null -ne (Get-Process -Id $t.Id -ErrorAction SilentlyContinue)
  if (-not $stillThere) {
    Write-Host ("已停止{0}（PID {1}）。" -f $t.Label, $t.Id) -ForegroundColor Green
  } else {
    try {
      Stop-Process -Id $t.Id -Force -ErrorAction Stop
      Write-Host ("已停止{0}（PID {1}）。" -f $t.Label, $t.Id) -ForegroundColor Green
    } catch {
      if ($null -eq (Get-Process -Id $t.Id -ErrorAction SilentlyContinue)) {
        Write-Host ("已停止{0}（PID {1}）。" -f $t.Label, $t.Id) -ForegroundColor Green
      } else {
        Write-Host ("无法停止{0}（PID {1}）：{2}" -f $t.Label, $t.Id, $_.Exception.Message) -ForegroundColor Red
      }
    }
  }
}

# 4) 等端口释放并汇报
$deadline = (Get-Date).AddSeconds(6)
$busy = @()
while ($true) {
  $busy = @()
  foreach ($port in $ports) {
    $owner = Get-PortOwner $port
    if ($owner -gt 0) { $busy += [pscustomobject]@{ Port = $port; Owner = $owner } }
  }
  if ($busy.Count -eq 0 -or (Get-Date) -ge $deadline) { break }
  Start-Sleep -Milliseconds 300
}
if ($busy.Count -eq 0) {
  Write-Host '端口 8080 / 5173 已释放，项目服务已停止。' -ForegroundColor Green
} else {
  foreach ($b in $busy) {
    Write-Host ("端口 {0} 仍被占用：{1}" -f $b.Port, (Get-ProcessLabel $b.Owner)) -ForegroundColor Yellow
  }
  Write-Host '以上占用端口的是无关程序？请在任务管理器中确认后手动结束后再试。' -ForegroundColor Yellow
}
exit 0
