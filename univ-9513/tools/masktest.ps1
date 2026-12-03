param([string]$Img)
Add-Type -AssemblyName System.Drawing
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @"
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;
public class MaskTest {
    public static int MaxRun(byte[] src, int w, int y, int mode, out int start) {
        int best = 0, bx = -1, run = 0, sx = 0;
        for (int x = 0; x < w; x++) {
            int i = (y * w + x) * 4;
            bool ok;
            if (mode == 0) ok = src[i] <= 52 && src[i+1] <= 52 && src[i+2] <= 52;
            else ok = src[i] >= 240 && src[i+1] >= 240 && src[i+2] >= 240;
            if (ok) { if (run == 0) sx = x; run++; if (run > best) { best = run; bx = sx; } } else run = 0;
        }
        start = bx; return best;
    }
    public static string Analyze(string path, int w, int h) {
        using (Bitmap bmp = new Bitmap(path)) {
            BitmapData d = bmp.LockBits(new Rectangle(0,0,w,h), ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb);
            byte[] src = new byte[w*h*4];
            try { Marshal.Copy(d.Scan0, src, 0, src.Length); } finally { bmp.UnlockBits(d); }
            int header = -1;
            for (int y = 0; y < 220; y++) { int st; if (MaxRun(src,w,y,0,out st) > 280) { header = y; break; } }
            int bottom = -1, x0=-1, x1=-1;
            if (header >= 0) {
                for (int y = h-1; y > header+8; y--) { int st; int r = MaxRun(src,w,y,1,out st); if (r > 380) { bottom=y; x0=st; x1=st+r-1; break; } }
            }
            return string.Format("headerRow={0} bottom={1} x0={2} x1={3}", header, bottom, x0, x1);
        }
    }
}
"@
foreach($img in $args){ Write-Host ("{0}: {1}" -f (Split-Path -Leaf $img), [MaskTest]::Analyze($img, 512, 640)) }
