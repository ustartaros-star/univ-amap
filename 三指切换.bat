@echo off
chcp 65001 >nul
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0amap-cast-mode.ps1" -Mode Toggle
echo.
pause
