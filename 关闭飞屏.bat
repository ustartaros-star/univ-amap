@echo off
chcp 65001 >nul
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0amap-cluster-cast.ps1" -Off %*
echo.
pause
