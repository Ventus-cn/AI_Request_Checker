#Requires -Version 5.1
<#
  AI 需求歧义审查器 · 一键启动
  入口：双击 启动项目.bat

  严格顺序：
    1. 启动后端（Spring Boot，8080），轮询 http://127.0.0.1:8080/api/reviews，
       拿到 HTTP 200 的 JSON 数组（也就是前端打开后立刻会调用的接口）才算就绪；
    2. 后端就绪后，才启动前端（Vite，5173），再确认首页可以访问；
    3. 最后才打开浏览器。

  后端起不来 / 等待超时 / 端口被其他程序占用时，脚本会直接报错退出，不会启动前端。
#>
param(
  [int]$BackendTimeoutSec = 240,
  [int]$FrontendTimeoutSec = 60,
  [switch]$NoBrowser,
  [switch]$BackendWorker,
  [switch]$FrontendWorker
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$root = $PSScriptRoot
$backendDir = Join-Path $root 'backend'
$frontendDir = Join-Path $root 'frontend'
$runtimeDir = Join-Path $root '.runtime'

# ---------------------------------------------------------------------------
# 子进程入口：由主流程用隐藏窗口启动，只负责运行对应的服务。
# ---------------------------------------------------------------------------
if ($BackendWorker) {
  $ErrorActionPreference = 'Continue'
  try {
    Set-Location -LiteralPath $backendDir
    & (Join-Path $backendDir 'run-local.ps1')
    exit $LASTEXITCODE
  } catch {
    Write-Host ('[backend] ' + $_.Exception.Message)
    exit 1
  }
}
if ($FrontendWorker) {
  $ErrorActionPreference = 'Continue'
  try {
    Set-Location -LiteralPath $frontendDir
    $npm = Get-Command 'npm.cmd' -ErrorAction SilentlyContinue
    if (-not $npm) { Write-Host '[frontend] npm.cmd not found'; exit 1 }
    & $npm.Source run dev -- --host 127.0.0.1 --strictPort
    exit $LASTEXITCODE
  } catch {
    Write-Host ('[frontend] ' + $_.Exception.Message)
    exit 1
  }
}

# ---------------------------------------------------------------------------
# 配置
# ---------------------------------------------------------------------------
$backendPort = 8080
$frontendPort = 5173
$backendProbeUrl = "http://127.0.0.1:$backendPort/api/reviews"
$frontendProbeUrl = "http://127.0.0.1:$frontendPort/"
$frontendEntryUrl = "http://localhost:$frontendPort/"

$backendPidFile = Join-Path $runtimeDir 'backend.pid'
$frontendPidFile = Join-Path $runtimeDir 'frontend.pid'
$backendOutLog = Join-Path $runtimeDir 'backend.out.log'
$backendErrLog = Join-Path $runtimeDir 'backend.err.log'
$frontendOutLog = Join-Path $runtimeDir 'frontend.out.log'
$frontendErrLog = Join-Path $runtimeDir 'frontend.err.log'

# ---------------------------------------------------------------------------
# 输出辅助
# ---------------------------------------------------------------------------
function Write-Step([string]$Text) {
  Write-Host ''
  Write-Host ('== ' + $Text) -ForegroundColor Cyan
}
function Write-Ok([string]$Text) { Write-Host ('   [完成] ' + $Text) -ForegroundColor Green }
function Write-Note([string]$Text) { Write-Host ('   ' + $Text) -ForegroundColor Gray }
function Write-Warn([string]$Text) { Write-Host ('   [注意] ' + $Text) -ForegroundColor Yellow }
function Fail([string]$Message) {
  Write-Host ''
  Write-Host ('启动失败：' + $Message) -ForegroundColor Red
  exit 1
}

# ---------------------------------------------------------------------------
# HTTP 探测：直接用 .NET 发请求并绕过系统代理，避免代理软件干扰本机探测。
# 返回 Status（拿不到响应时为 0）和 Body。
# ---------------------------------------------------------------------------
function Get-HttpResult([string]$Url, [int]$TimeoutMs = 1500) {
  $response = $null
  try {
    $request = [System.Net.HttpWebRequest][System.Net.WebRequest]::Create($Url)
    $request.Method = 'GET'
    $request.Timeout = $TimeoutMs
    $request.ReadWriteTimeout = $TimeoutMs
    $request.Proxy = $null
    $request.KeepAlive = $false
    $request.AllowAutoRedirect = $false
    $response = $request.GetResponse()
    $code = [int]$response.StatusCode
    $body = ''
    try {
      $reader = New-Object System.IO.StreamReader($response.GetResponseStream(), [System.Text.Encoding]::UTF8)
      $body = $reader.ReadToEnd()
      $reader.Dispose()
    } catch { $body = '' }
    return [pscustomobject]@{ Status = $code; Body = $body }
  } catch [System.Net.WebException] {
    $webResponse = $_.Exception.Response
    if ($null -ne $webResponse) {
      $code = 0
      try { $code = [int]$webResponse.StatusCode } catch { $code = 0 }
      try { $webResponse.Close() } catch { }
      return [pscustomobject]@{ Status = $code; Body = '' }
    }
    return [pscustomobject]@{ Status = 0; Body = '' }
  } catch {
    return [pscustomobject]@{ Status = 0; Body = '' }
  } finally {
    if ($null -ne $response) { try { $response.Close() } catch { } }
  }
}

# 后端就绪 = 前端首屏会调用的 GET /api/reviews 已经返回 200，且响应体是 JSON 数组。
function Test-BackendReady {
  $result = Get-HttpResult $backendProbeUrl
  if ($result.Status -ne 200) { return $false }
  return $result.Body.TrimStart().StartsWith('[')
}

# 前端就绪 = 首页返回 200，且返回的是本项目带 #app 挂载点的页面。
function Test-FrontendReady {
  $result = Get-HttpResult $frontendProbeUrl
  if ($result.Status -ne 200) { return $false }
  return ($result.Body -match '<div\s+id="app"')
}

# ---------------------------------------------------------------------------
# 端口 / 进程辅助
# ---------------------------------------------------------------------------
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
# 端口上的进程是否属于本项目：命令行里有项目根目录，或父进程链里有
# （Spring Boot 的 Java 子进程命令行只有临时 argfile，但 Maven 父进程带有项目路径）。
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
# 结束进程及其子进程（PowerShell → Maven → Java / PowerShell → npm → node）。
function Stop-ProcessTree([int]$ProcessId) {
  try {
    $tk = Start-Process -FilePath 'taskkill.exe' -ArgumentList @('/PID', $ProcessId, '/T', '/F') -WindowStyle Hidden -Wait -PassThru
    return ($tk.ExitCode -eq 0)
  } catch { return $false }
}

# ---------------------------------------------------------------------------
# 等待就绪。返回 'ready' / 'exited'（启动的子进程提前退出）/ 'timeout'。
# ---------------------------------------------------------------------------
function Wait-ForReady {
  param(
    [string]$Name,
    [scriptblock]$Probe,
    $ChildProcess = $null,
    [int]$TimeoutSec
  )
  $watch = [System.Diagnostics.Stopwatch]::StartNew()
  $lastNotice = 0
  while ($true) {
    if (& $Probe) { return 'ready' }
    $elapsed = [int]$watch.Elapsed.TotalSeconds
    if ($null -ne $ChildProcess) {
      $exited = $false
      try { $ChildProcess.Refresh(); $exited = $ChildProcess.HasExited } catch { $exited = $false }
      if ($exited) {
        Start-Sleep -Milliseconds 400
        if (& $Probe) { return 'ready' }
        return 'exited'
      }
    }
    if ($elapsed -ge $TimeoutSec) { return 'timeout' }
    if (($elapsed - $lastNotice) -ge 5) {
      Write-Note ("等待{0}就绪…… 已等待 {1} 秒（最长 {2} 秒）" -f $Name, $elapsed, $TimeoutSec)
      $lastNotice = $elapsed
    }
    Start-Sleep -Milliseconds 1000
  }
}

function Show-LogTail([string]$Label, [string[]]$Paths, [int]$Lines = 25) {
  Write-Host ''
  Write-Host ('----- ' + $Label + '（日志末尾）-----') -ForegroundColor DarkGray
  foreach ($path in $Paths) {
    if (-not (Test-Path -LiteralPath $path)) { continue }
    Write-Host ('[' + (Split-Path -Leaf $path) + ']') -ForegroundColor DarkGray
    $tail = @(Get-Content -LiteralPath $path -Tail $Lines -ErrorAction SilentlyContinue)
    if ($tail.Count -eq 0) { Write-Host '  （空）' -ForegroundColor DarkGray }
    foreach ($line in $tail) { Write-Host ('  ' + $line) -ForegroundColor DarkGray }
  }
  Write-Host '----- 日志结束 -----' -ForegroundColor DarkGray
}

# 以隐藏的 PowerShell 子进程运行本脚本的 -BackendWorker / -FrontendWorker 分支。
function Start-Worker {
  param([string]$WorkerSwitch, [string]$OutLog, [string]$ErrLog, [string]$PidFile)
  Remove-Item -LiteralPath $OutLog -Force -ErrorAction SilentlyContinue
  Remove-Item -LiteralPath $ErrLog -Force -ErrorAction SilentlyContinue
  $arguments = '-NoProfile -ExecutionPolicy Bypass -File "' + $PSCommandPath + '" -' + $WorkerSwitch
  $proc = Start-Process -FilePath 'powershell.exe' -ArgumentList $arguments -WorkingDirectory $root `
    -WindowStyle Hidden -RedirectStandardOutput $OutLog -RedirectStandardError $ErrLog -PassThru
  Set-Content -LiteralPath $PidFile -Value $proc.Id -Encoding Ascii
  return $proc
}

# ===========================================================================
# 主流程
# ===========================================================================
Write-Host ''
Write-Host '==============================================' -ForegroundColor Cyan
Write-Host '  AI 需求歧义审查器 · 一键启动' -ForegroundColor Cyan
Write-Host '  顺序：后端启动并确认就绪 → 再启动前端 → 打开页面' -ForegroundColor DarkGray
Write-Host '==============================================' -ForegroundColor Cyan

# ---------- 0. 环境检查 ----------
Write-Step '检查运行环境'
foreach ($tool in @('node', 'npm')) {
  if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
    Fail ("未找到 {0}。请先安装 Node.js 18 或更高版本。" -f $tool)
  }
}
if (-not (Test-Path -LiteralPath (Join-Path $backendDir 'run-local.ps1'))) {
  Fail '未找到 backend/run-local.ps1，项目文件不完整。'
}
if (-not (Test-Path -LiteralPath (Join-Path $frontendDir 'package.json'))) {
  Fail '未找到 frontend/package.json，项目文件不完整。'
}
$npmCmd = Get-Command 'npm.cmd' -ErrorAction SilentlyContinue
if (-not $npmCmd) { Fail '未找到 npm.cmd。请重新安装 Node.js。' }

New-Item -ItemType Directory -Force -Path $runtimeDir | Out-Null

if (-not (Test-Path -LiteralPath (Join-Path $frontendDir 'node_modules'))) {
  Write-Note '未找到 frontend/node_modules，先执行 npm install（可能需要几分钟）……'
  $previousEap = $ErrorActionPreference
  $ErrorActionPreference = 'Continue'
  Push-Location -LiteralPath $frontendDir
  try {
    & $npmCmd.Source install --no-audit --no-fund
    $npmExit = $LASTEXITCODE
  } finally {
    Pop-Location
    $ErrorActionPreference = $previousEap
  }
  if ($npmExit -ne 0) { Fail 'npm install 失败，请检查网络后重试。' }
  Write-Ok '前端依赖安装完成。'
} else {
  Write-Ok 'Node.js / npm 与项目文件检查通过。'
}

# ---------- 1. 后端 ----------
Write-Step ("第 1 步：启动后端并确认就绪（端口 {0}）" -f $backendPort)
$backendReady = $false
if (Test-BackendReady) {
  $backendReady = $true
  Write-Ok '后端已经在运行且接口可用，直接复用。'
} else {
  $owner = Get-PortOwner $backendPort
  if ($owner -gt 0) {
    if (Test-ProjectProcess $owner) {
      Write-Warn ("端口 {0} 已被本项目的进程占用（{1}），但接口还没就绪，继续等待……" -f $backendPort, (Get-ProcessLabel $owner))
      $state = Wait-ForReady -Name '后端' -Probe { Test-BackendReady } -TimeoutSec $BackendTimeoutSec
      if ($state -ne 'ready') {
        Fail ("后端在 {0} 秒内没有就绪，已中止，不会启动前端。请查看后端窗口或日志后重试。" -f $BackendTimeoutSec)
      }
      $backendReady = $true
      Write-Ok '后端接口已就绪（复用现有进程）。'
    } else {
      Fail ("端口 {0} 被其他程序占用（{1}）。已中止，不会启动前端。请关闭占用端口的程序后重试。" -f $backendPort, (Get-ProcessLabel $owner))
    }
  }

  if (-not $backendReady) {
    Remove-Item -LiteralPath $backendPidFile -Force -ErrorAction SilentlyContinue
    Write-Note '后端尚未运行，正在启动 Spring Boot（后台运行，请稍候）……'
    Write-Note ("后端日志：{0}" -f $backendOutLog)
    $backendProc = Start-Worker -WorkerSwitch 'BackendWorker' -OutLog $backendOutLog -ErrLog $backendErrLog -PidFile $backendPidFile
    Write-Note ("后端进程 PID {0}；等待接口 {1} 返回 200……" -f $backendProc.Id, $backendProbeUrl)

    $watch = [System.Diagnostics.Stopwatch]::StartNew()
    $state = Wait-ForReady -Name '后端' -Probe { Test-BackendReady } -ChildProcess $backendProc -TimeoutSec $BackendTimeoutSec
    $watch.Stop()

    if ($state -eq 'ready') {
      $backendReady = $true
      Write-Ok ("后端已就绪（用时 {0} 秒）：{1}" -f [int]$watch.Elapsed.TotalSeconds, $backendProbeUrl)
    } else {
      if ($state -eq 'exited') {
        $exitCode = $null
        try { $exitCode = $backendProc.ExitCode } catch { }
        Show-LogTail '后端日志' @($backendOutLog, $backendErrLog)
        if ($null -ne $exitCode) {
          Fail ("后端进程提前退出（退出码 {0}），没有启动前端。请根据上面的日志排查后重试。" -f $exitCode)
        } else {
          Fail '后端进程提前退出，没有启动前端。请根据上面的日志排查后重试。'
        }
      }
      [void](Stop-ProcessTree $backendProc.Id)
      Remove-Item -LiteralPath $backendPidFile -Force -ErrorAction SilentlyContinue
      Show-LogTail '后端日志' @($backendOutLog, $backendErrLog)
      Fail ("后端在 {0} 秒内没有就绪，已停止该后端进程，没有启动前端。请根据上面的日志排查后重试。" -f $BackendTimeoutSec)
    }
  }
}

# ---------- 2. 前端（只有后端确认就绪后才会走到这里） ----------
Write-Step ("第 2 步：后端已就绪，启动前端（端口 {0}）" -f $frontendPort)
$frontendReady = $false
if (Test-FrontendReady) {
  $frontendReady = $true
  Write-Ok '前端已经在运行，直接复用。'
} else {
  $owner = Get-PortOwner $frontendPort
  if ($owner -gt 0) {
    if (Test-ProjectProcess $owner) {
      Write-Warn ("端口 {0} 已被本项目的进程占用（{1}），但页面还没就绪，继续等待……" -f $frontendPort, (Get-ProcessLabel $owner))
      $state = Wait-ForReady -Name '前端' -Probe { Test-FrontendReady } -TimeoutSec $FrontendTimeoutSec
      if ($state -ne 'ready') {
        Fail ("前端在 {0} 秒内没有就绪。后端仍在运行，请查看前端日志后重新运行本启动器。" -f $FrontendTimeoutSec)
      }
      $frontendReady = $true
      Write-Ok '前端页面已就绪（复用现有进程）。'
    } else {
      Fail ("端口 {0} 被其他程序占用（{1}）。后端已就绪，但前端无法启动；请关闭占用端口的程序后重新运行本启动器。" -f $frontendPort, (Get-ProcessLabel $owner))
    }
  }

  if (-not $frontendReady) {
    Remove-Item -LiteralPath $frontendPidFile -Force -ErrorAction SilentlyContinue
    Write-Note '正在启动 Vite 开发服务器（后台运行）……'
    Write-Note ("前端日志：{0}" -f $frontendOutLog)
    $frontendProc = Start-Worker -WorkerSwitch 'FrontendWorker' -OutLog $frontendOutLog -ErrLog $frontendErrLog -PidFile $frontendPidFile
    Write-Note ("前端进程 PID {0}；等待页面 {1} 可以访问……" -f $frontendProc.Id, $frontendProbeUrl)

    $watch = [System.Diagnostics.Stopwatch]::StartNew()
    $state = Wait-ForReady -Name '前端' -Probe { Test-FrontendReady } -ChildProcess $frontendProc -TimeoutSec $FrontendTimeoutSec
    $watch.Stop()

    if ($state -eq 'ready') {
      $frontendReady = $true
      Write-Ok ("前端已就绪（用时 {0} 秒）：{1}" -f [int]$watch.Elapsed.TotalSeconds, $frontendEntryUrl)
    } else {
      if ($state -eq 'timeout') { [void](Stop-ProcessTree $frontendProc.Id) }
      Remove-Item -LiteralPath $frontendPidFile -Force -ErrorAction SilentlyContinue
      Show-LogTail '前端日志' @($frontendOutLog, $frontendErrLog)
      if ($state -eq 'exited') {
        Fail '前端进程提前退出。后端仍在运行，请根据上面的日志排查后重新运行本启动器。'
      }
      Fail ("前端在 {0} 秒内没有就绪，已停止该前端进程。后端仍在运行，请根据上面的日志排查后重新运行本启动器。" -f $FrontendTimeoutSec)
    }
  }
}

# ---------- 3. 打开浏览器 ----------
Write-Step '第 3 步：打开页面'
if ($NoBrowser) {
  Write-Note '已指定 -NoBrowser，不自动打开浏览器。'
} else {
  try {
    Start-Process $frontendEntryUrl
    Write-Ok ("已用默认浏览器打开：{0}" -f $frontendEntryUrl)
  } catch {
    Write-Warn ("未能自动打开浏览器，请手动访问：{0}" -f $frontendEntryUrl)
  }
}

Write-Host ''
Write-Host '==============================================' -ForegroundColor Green
Write-Host '  启动完成：后端已就绪，前端已可访问' -ForegroundColor Green
Write-Host ("  前端页面：{0}" -f $frontendEntryUrl) -ForegroundColor Cyan
Write-Host ("  后端接口：{0}" -f $backendProbeUrl) -ForegroundColor Cyan
Write-Host '  两个服务都在后台运行，关闭本窗口不会停止它们。' -ForegroundColor Gray
Write-Host '  停止服务：双击 停止项目.bat（或运行 停止项目.ps1）。' -ForegroundColor Gray
Write-Host ("  运行日志目录：{0}" -f $runtimeDir) -ForegroundColor Gray
Write-Host '==============================================' -ForegroundColor Green
exit 0
