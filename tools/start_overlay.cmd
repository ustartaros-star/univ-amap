@echo off
cd /d "C:\Deepseek\Nav9.5.0013"
if exist _overlay.pid del _overlay.pid
if exist _overlay.stop del _overlay.stop
start "" /b powershell -NoProfile -ExecutionPolicy Bypass -File "C:\Deepseek\Nav9.5.0013\仪表盘叠加.ps1"
