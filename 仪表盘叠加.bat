@echo off
setlocal
cd /d "%~dp0"

rem stop previous instance if any
if exist "_overlay.pid" (
    for /f "usebackq delims=" %%p in ("_overlay.pid") do taskkill /PID %%p /F >nul 2>&1
    del "_overlay.pid" >nul 2>&1
)
del "_overlay.stop" >nul 2>&1

start "" powershell -WindowStyle Hidden -NoProfile -ExecutionPolicy Bypass -File "%~dp0overlay_dashboard.ps1" %*
ping -n 4 127.0.0.1 >nul

if exist "%~dp0_overlay.pid" (
    echo Overlay started. It follows the scrcpy window.
) else (
    echo Overlay failed to start.
    echo Check dashboard_fg.png / dashboard_shadow.png, or run: python gen_dashboard.py
)
ping -n 3 127.0.0.1 >nul
