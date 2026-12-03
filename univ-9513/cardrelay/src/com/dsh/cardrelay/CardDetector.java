package com.dsh.cardrelay;

/**
 * Detects the Amap navigation info card (turn-by-turn header + junction image + ETA bar)
 * inside the main-screen frame.
 *
 * Detection rules (reverse engineered from the HMI):
 *   - the card header is a solid near-black band (RGB < 52) at least 280 px wide;
 *   - the ETA bar is a solid near-white band (RGB > 240) at least 380 px wide below it;
 *   - card bottom = last row of the white band; card top = just above the black header.
 */
public final class CardDetector {

    /** fixed scan window on the main screen that always contains the card */
    public static final int SCAN_W = 520;
    public static final int SCAN_H = 660;

    public int x, y, w, h;
    public boolean found;

    public boolean detect(byte[] rgba, int width, int rowStride) {
        found = false;
        int maxX = Math.min(width, SCAN_W);

        int headerRow = -1;
        for (int yy = 0; yy < Math.min(220, SCAN_H); yy++) {
            if (maxRun(rgba, yy * rowStride, maxX, 0) > 280) {
                headerRow = yy;
                break;
            }
        }
        if (headerRow < 0) return false;

        int bandTop = -1, x0 = -1, x1 = -1;
        for (int yy = headerRow + 40; yy < SCAN_H; yy++) {
            int[] r = maxRunWithStart(rgba, yy * rowStride, maxX, 1);
            if (r[0] > 380) {
                bandTop = yy;
                x0 = r[1];
                x1 = r[1] + r[0] - 1;
                break;
            }
        }
        if (bandTop < 0) return false;

        int bw = x1 - x0 + 1;
        double need = 0.35 * bw;
        int bottom = bandTop, low = 0;
        for (int yy = bandTop; yy < SCAN_H; yy++) {
            int white = 0;
            int base = yy * rowStride;
            for (int xx = x0; xx <= x1; xx++) {
                int i = base + xx * 4;
                if ((rgba[i] & 0xFF) >= 240 && (rgba[i + 1] & 0xFF) >= 240 && (rgba[i + 2] & 0xFF) >= 240) {
                    white++;
                }
            }
            if (white > need) {
                bottom = yy;
                low = 0;
            } else {
                low++;
                if (low >= 3) break;
            }
        }

        int left = Math.max(0, x0 - 2);
        int right = Math.min(SCAN_W - 1, x1 + 2);
        int top = Math.max(0, headerRow - 18);
        int bot = Math.min(SCAN_H - 1, bottom + 2);

        x = left;
        y = top;
        w = right - left + 1;
        h = bot - top + 1;
        found = w > 100 && h > 60;
        return found;
    }

    private static int maxRun(byte[] b, int base, int width, int mode) {
        int best = 0, run = 0;
        for (int xx = 0; xx < width; xx++) {
            int i = base + xx * 4;
            boolean ok;
            if (mode == 0) {
                ok = (b[i] & 0xFF) <= 52 && (b[i + 1] & 0xFF) <= 52 && (b[i + 2] & 0xFF) <= 52;
            } else {
                ok = (b[i] & 0xFF) >= 240 && (b[i + 1] & 0xFF) >= 240 && (b[i + 2] & 0xFF) >= 240;
            }
            if (ok) {
                run++;
                if (run > best) best = run;
            } else {
                run = 0;
            }
        }
        return best;
    }

    private static int[] maxRunWithStart(byte[] b, int base, int width, int mode) {
        int best = 0, run = 0, startX = 0, bestStart = -1;
        for (int xx = 0; xx < width; xx++) {
            int i = base + xx * 4;
            boolean ok;
            if (mode == 0) {
                ok = (b[i] & 0xFF) <= 52 && (b[i + 1] & 0xFF) <= 52 && (b[i + 2] & 0xFF) <= 52;
            } else {
                ok = (b[i] & 0xFF) >= 240 && (b[i + 1] & 0xFF) >= 240 && (b[i + 2] & 0xFF) >= 240;
            }
            if (ok) {
                if (run == 0) startX = xx;
                run++;
                if (run > best) {
                    best = run;
                    bestStart = startX;
                }
            } else {
                run = 0;
            }
        }
        return new int[]{best, bestStart};
    }
}
