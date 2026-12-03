@echo off
setlocal
cd /d "%~dp0"

echo stop> "%~dp0_overlay.stop"
ping -n 3 127.0.0.1 >nul
if exist "_overlay.pid" (
    for /f "usebackq delims=" %%p in ("_overlay.pid") do taskkill /PID %%p /F >nul 2>&1
    del "_overlay.pid" >nul 2>&1
)
del "_overlay.stop" >nul 2>&1
echo Overlay stopped.
ping -n 2 127.0.0.1 >nul
