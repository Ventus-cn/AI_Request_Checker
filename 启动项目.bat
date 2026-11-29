@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0启动项目.ps1"
if errorlevel 1 (
  echo.
  echo 启动失败，请查看 PowerShell 窗口中的报错信息。
  pause
)
endlocal
