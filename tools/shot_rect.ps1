param([int]$X = 83, [int]$Y = 616, [int]$W = 1100, [int]$H = 412, [string]$Out = 'C:\Deepseek\Nav9.5.0013\shots\overlay_ok.png')
Add-Type -AssemblyName System.Drawing
$b = New-Object System.Drawing.Bitmap $W, $H
$g = [System.Drawing.Graphics]::FromImage($b)
$g.CopyFromScreen($X, $Y, 0, 0, $b.Size)
$b.Save($Out)
Write-Host "saved $Out"
