@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
title AI 需求歧义审查器 - 一键启动
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0启动项目.ps1"
set "exitCode=%errorlevel%"
echo.
if "%exitCode%"=="0" (
  echo 启动完成：服务在后台运行，关闭本窗口不会停止服务。
  echo 停止服务请双击“停止项目.bat”。
) else (
  echo 启动失败（退出码 %exitCode%）。请按上面的提示处理后重试。
)
echo.
pause
endlocal & exit /b %exitCode%
