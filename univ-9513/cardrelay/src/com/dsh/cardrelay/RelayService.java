package com.dsh.cardrelay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.nio.ByteBuffer;

/**
 * MediaProjection-based relay:
 *   main screen (display 0) -> detect the navigation card region -> draw only that region
 *   as an overlay window on the cluster display (the "overlay view" display, id != 0).
 *
 * The card region is re-detected every frame; no fixed cropping of the whole screen is used
 * and nothing outside the card is ever copied to the cluster.
 */
public class RelayService extends Service {
    private static final String TAG = "CardRelay";
    public static final String ACTION_START = "com.dsh.cardrelay.START";
    public static final String EXTRA_RESULT_CODE = "resultCode";
    public static final String EXTRA_RESULT_DATA = "resultData";

    private static final int MAIN_W = 1920;
    private static final int MAIN_H = 720;

    /** card anchor inside the cluster display (1920x720), the old junction-image slot */
    private static final int TARGET_X = 1400;
    private static final int TARGET_Y = 40;

    private static final long MIN_FRAME_MS = 66;  // ~15 fps is plenty for this card
    private static final int NOTIF_ID = 42;

    private HandlerThread thread;
    private Handler handler;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private final CardDetector detector = new CardDetector();
    private final Bitmap[] buffers = new Bitmap[2];
    private int backIndex = 0;
    private byte[] scanBytes;
    private Bitmap scanBitmap;
    private long lastFrameAt;

    private WindowManager wm;
    private CardOverlayView overlayView;
    private WindowManager.LayoutParams lp;
    private boolean overlayAdded;
    private int lastW = -1, lastH = -1;
    private int targetDisplayId = -1;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        startForeground(NOTIF_ID, buildNotification());
        thread = new HandlerThread("cardrelay");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_START.equals(intent.getAction())) {
            int code = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
            Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            if (data != null) {
                handler.post(() -> startCapture(code, data));
            }
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startCapture(int resultCode, Intent data) {
        try {
            if (projection != null) return;
            MediaProjectionManager mpm =
                    (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(resultCode, data);
            if (projection == null) {
                Log.e(TAG, "getMediaProjection returned null");
                return;
            }

            int density = getResources().getDisplayMetrics().densityDpi;
            imageReader = ImageReader.newInstance(MAIN_W, MAIN_H, PixelFormat.RGBA_8888, 3);
            imageReader.setOnImageAvailableListener(this::onImage, handler);
            virtualDisplay = projection.createVirtualDisplay(
                    "cardrelay", MAIN_W, MAIN_H, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(), null, handler);

            scanBytes = new byte[CardDetector.SCAN_W * CardDetector.SCAN_H * 4];
            scanBitmap = Bitmap.createBitmap(CardDetector.SCAN_W, CardDetector.SCAN_H, Bitmap.Config.ARGB_8888);
            buffers[0] = Bitmap.createBitmap(CardDetector.SCAN_W, CardDetector.SCAN_H, Bitmap.Config.ARGB_8888);
            buffers[1] = Bitmap.createBitmap(CardDetector.SCAN_W, CardDetector.SCAN_H, Bitmap.Config.ARGB_8888);

            setupOverlay();
            sendAmapBroadcasts();
            Log.i(TAG, "capture started, target display = " + targetDisplayId);
        } catch (Throwable t) {
            Log.e(TAG, "startCapture failed", t);
        }
    }

    // ---------------------------------------------------------------- capture

    private void onImage(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null) return;
            long now = SystemClock.uptimeMillis();
            if (now - lastFrameAt < MIN_FRAME_MS) return;
            lastFrameAt = now;

            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buf = plane.getBuffer();
            int rowStride = plane.getRowStride();
            int pixelStride = plane.getPixelStride();
            if (pixelStride != 4) return;

            // copy only the card scan window out of the frame (no full-screen copy)
            int rowBytes = CardDetector.SCAN_W * 4;
            for (int yy = 0; yy < CardDetector.SCAN_H; yy++) {
                int srcPos = yy * rowStride;
                buf.position(srcPos);
                buf.get(scanBytes, yy * rowBytes, rowBytes);
            }
            scanBitmap.copyPixelsFromBuffer(ByteBuffer.wrap(scanBytes));

            boolean found = detector.detect(scanBytes, CardDetector.SCAN_W, CardDetector.SCAN_W * 4);
            if (!found) {
                postHide();
                return;
            }

            Bitmap back = buffers[backIndex];
            Canvas canvas = new Canvas(back);
            Rect src = new Rect(0, 0, CardDetector.SCAN_W, CardDetector.SCAN_H);
            Rect dst = new Rect(0, 0, CardDetector.SCAN_W, CardDetector.SCAN_H);
            canvas.drawBitmap(scanBitmap, src, dst, null);

            final Bitmap front = back;
            final int rx = detector.x, ry = detector.y, rw = detector.w, rh = detector.h;
            backIndex = 1 - backIndex;
            handler.post(() -> applyFrame(front, rx, ry, rw, rh));
        } catch (Throwable t) {
            Log.w(TAG, "frame failed: " + t);
        } finally {
            if (image != null) image.close();
        }
    }

    private void postHide() {
        handler.post(() -> {
            if (overlayView != null && overlayView.getVisibility() != View.INVISIBLE) {
                overlayView.setVisibility(View.INVISIBLE);
            }
        });
    }

    private void applyFrame(Bitmap frame, int x, int y, int w, int h) {
        if (!overlayAdded) {
            setupOverlay();
            if (!overlayAdded) return;
        }
        if (w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            lp.width = w;
            lp.height = h;
            try {
                wm.updateViewLayout(overlayView, lp);
            } catch (Throwable t) {
                Log.w(TAG, "updateViewLayout failed: " + t);
            }
        }
        overlayView.setFrame(frame, x, y, w, h);
        if (overlayView.getVisibility() != View.VISIBLE) {
            overlayView.setVisibility(View.VISIBLE);
        }
    }

    // ---------------------------------------------------------------- overlay

    private void setupOverlay() {
        if (overlayAdded) return;
        try {
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            Display target = null;
            for (Display d : dm.getDisplays()) {
                if (d.getDisplayId() != Display.DEFAULT_DISPLAY) {
                    target = d;
                    break;
                }
            }
            if (target == null) {
                Log.w(TAG, "no secondary display yet");
                return;
            }
            targetDisplayId = target.getDisplayId();
            Context displayContext = createDisplayContext(target);
            wm = (WindowManager) displayContext.getSystemService(WINDOW_SERVICE);

            overlayView = new CardOverlayView(displayContext);
            overlayView.setVisibility(View.INVISIBLE);

            lp = new WindowManager.LayoutParams();
            lp.type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            lp.format = PixelFormat.TRANSLUCENT;
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = TARGET_X;
            lp.y = TARGET_Y;
            lp.width = 10;
            lp.height = 10;
            wm.addView(overlayView, lp);
            overlayAdded = true;
            Log.i(TAG, "overlay added on display " + targetDisplayId);
        } catch (Throwable t) {
            Log.e(TAG, "setupOverlay failed: " + t);
            overlayAdded = false;
        }
    }

    // ---------------------------------------------------------------- amap protocol

    private void sendAmapBroadcasts() {
        try {
            ComponentName receiver = new ComponentName("com.autonavi.amapauto",
                    "com.autonavi.amapauto.adapter.internal.AmapAutoBroadcastReceiver");

            Intent mode = new Intent("AUTONAVI_STANDARD_BROADCAST_RECV");
            mode.setComponent(receiver);
            mode.putExtra("KEY_TYPE", 10116);
            mode.putExtra("EXTSCREEN_OPERATE_TYPE", 0);
            mode.putExtra("EXTSCREEN_WINDOW_INFO", 1001);
            mode.putExtra("EXTSCREEN_MODE_INFO", 2);
            sendBroadcast(mode);

            Intent cross = new Intent("AUTONAVI_STANDARD_BROADCAST_RECV");
            cross.setComponent(receiver);
            cross.putExtra("KEY_TYPE", 10105);
            cross.putExtra("EXTRA_EXTERNAL_ENGINE_ID", 1001);
            cross.putExtra("EXTRA_EXTERNAL_CROSS_CONTROL", false);
            sendBroadcast(cross);
        } catch (Throwable t) {
            Log.w(TAG, "amap broadcast failed: " + t);
        }
    }

    // ---------------------------------------------------------------- notification

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("cardrelay", "CardRelay",
                    NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "cardrelay")
                : new Notification.Builder(this);
        return b.setContentTitle("CardRelay")
                .setContentText("navigation card -> cluster display")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        try {
            if (overlayAdded && wm != null && overlayView != null) wm.removeView(overlayView);
        } catch (Throwable ignore) {
        }
        if (imageReader != null) imageReader.close();
        if (virtualDisplay != null) virtualDisplay.release();
        if (projection != null) projection.stop();
        if (thread != null) thread.quitSafely();
        super.onDestroy();
    }
}

