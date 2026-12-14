# 原版高德 APK（分卷）

本目录存放**原版高德车机版 9.5.0.600013** APK（未做任何修改），用于构建本项目飞屏包：
`build_own.ps1` 默认 `-BaseApk` 需要这个原包（或同版本同签名的包）。

Gitee 免费仓库单文件限制 50MB，而原包约 156.8MB，因此拆成 4 个分卷存放：

- `amap-auto-9.5.0.600013-original.apk.part1` ~ part4

## 合并方法（Windows 自带命令，无需额外工具）

双击 `合并原版APK.bat`，或在 cmd 中执行：

```bat
copy /b amap-auto-9.5.0.600013-original.apk.part1+amap-auto-9.5.0.600013-original.apk.part2+amap-auto-9.5.0.600013-original.apk.part3+amap-auto-9.5.0.600013-original.apk.part4 amap-auto-9.5.0.600013-original.apk
```

PowerShell：

```powershell
$parts = 1..4 | ForEach-Object { "amap-auto-9.5.0.600013-original.apk.part$_" }
$out = [IO.File]::Create("amap-auto-9.5.0.600013-original.apk")
foreach ($p in $parts) { $b=[IO.File]::ReadAllBytes($p); $out.Write($b,0,$b.Length) }
$out.Close()
```

## 校验

- 原文件大小：164447580 字节（约 156.8MB）
- SHA-256：`de29283db05840661d92d50ddf34927b11ea006522770df3f09b7e3bdaec3c50`

合并后可执行 `certutil -hashfile amap-auto-9.5.0.600013-original.apk SHA256` 对比。
