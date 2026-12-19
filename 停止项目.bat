@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
title AI 需求歧义审查器 - 停止服务
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0停止项目.ps1"
set "exitCode=%errorlevel%"
echo.
if not "%exitCode%"=="0" echo 停止脚本执行出错（退出码 %exitCode%）。
pause
endlocal & exit /b %exitCode%
