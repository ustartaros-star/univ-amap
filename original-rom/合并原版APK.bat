@echo off
rem 将原版高德 9.5.0.600013 分卷合并为 APK（Windows 自带 copy 命令）
cd /d %~dp0
copy /b amap-auto-9.5.0.600013-original.apk.part1+amap-auto-9.5.0.600013-original.apk.part2+amap-auto-9.5.0.600013-original.apk.part3+amap-auto-9.5.0.600013-original.apk.part4 amap-auto-9.5.0.600013-original.apk
echo.
echo 合并完成：amap-auto-9.5.0.600013-original.apk
pause
