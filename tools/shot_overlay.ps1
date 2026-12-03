Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms
$b = New-Object System.Drawing.Bitmap 1100, 412
$g = [System.Drawing.Graphics]::FromImage($b)
$g.CopyFromScreen(76, 932, 0, 0, $b.Size)
$b.Save('C:\Deepseek\Nav9.5.0013\shots\overlay_probe.png')
Write-Host 'saved'
