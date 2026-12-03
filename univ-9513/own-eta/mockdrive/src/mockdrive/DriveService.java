package com.mockdrive;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/**
 * 模拟行驶。
 *
 * 模式（Intent extra: mode）：
 *   fixed  —— 定位钉在一点               lat/lon
 *   line   —— 从 A 直线开到 B             lat1/lon1/lat2/lon2；speed 决定用时
 *   file   —— 读 /sdcard/Android/data/com.mockdrive/files/mockdrive_route.txt
 *             每行 "lat,lon[,speed_kmh]"；多行=折线
 *   follow —— 【实验】沿着高德「当前导航路线」开：听高德的导航广播，
 *             用「到下一动作距离 / 剩余全程」的下降量当反馈，自动搜索行驶方向
 *
 * 速度（Intent extra: speed，单位 km/h）：
 *   所有模式都生效；运行中可再发 com.mockdrive.CONFIG 广播改速度，不用重启服务。
 */
public class DriveService extends Service {

    private static final String TAG = "MockDrive";
    private static final String CH = "drive";
    private static final int NOTI = 2001;

    /** 默认起点：宁波鄞州（与之前测试一致） */
    private static final double START_LAT = 29.84230;
    private static final double START_LON = 121.47260;
    private static final double END_LAT = 29.87350;
    private static final double END_LON = 121.55050;
    private static final double DEFAULT_SPEED_KMH = 60.0;

    /** 移动积分步长；高德广播约 1Hz，用 500ms 走得更顺 */
    private static final long TICK_MS = 500L;

    /** 跟随模式：搜索方向用的角度表（相对基准航向） */
    private static final double[] PROBES = {
            0, 22, -22, 45, -45, 68, -68, 90, -90, 112, -112, 135, -135, 160, -160, 180
    };
    /** 转弯后的搜索顺序：先试左右 90°，再试斜向 */
    private static final double[] PROBE_TURN = {
            90, -90, 45, -45, 135, -135, 180, 22, -22, 68, -68, 112, -112
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LocationManager lm;
    private volatile boolean running;
    private boolean stopAtEnd;

    private final List<double[]> route = new ArrayList<>();
    private int segIndex = 0;
    private double lat;
    private double lon;
    private String source = "";
    private String mode = "";

    /** 当前目标速度（km/h），运行中可改 */
    private volatile double speedKmh = DEFAULT_SPEED_KMH;
    /** 航向，0=北，90=东 */
    private volatile double headingDeg = 0;

    // ---- follow 模式状态 ----
    private double baseHeading = 0;
    private int probeIdx = -1;
    private boolean headingLocked = false;
    private int refSeg = -1;
    private int refRoute = -1;
    private long refStamp = 0;
    private long lastRerouteLogMs = 0;
    /** 上一次「进度正常」的位置/航向：方向走错时回滚到这里再试（虚拟定位可以倒退） */
    private double goodLat = 0;
    private double goodLon = 0;
    private double goodHeading = 0;
    private int badCount = 0;
    private boolean turnMode = false;
    private File logFile;

    private long lastTickMs = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            try {
                long now = SystemClock.elapsedRealtime();
                double dt = lastTickMs == 0 ? TICK_MS / 1000.0 : (now - lastTickMs) / 1000.0;
                lastTickMs = now;
                if (dt <= 0 || dt > 5) {
                    dt = TICK_MS / 1000.0;
                }
                if ("follow".equals(mode)) {
                    followStep(dt);
                } else if ("line".equals(mode)) {
                    lineStep(dt);
                } else if ("free".equals(mode)) {
                    freeStep(dt);
                } else if ("random".equals(mode)) {
                    randomStep(dt);
                } else {
                    routeStep(dt);
                }
            } catch (Throwable t) {
                Log.e(TAG, "step failed", t);
            }
            if (running) {
                handler.postDelayed(this, TICK_MS);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        logFile = new File(getExternalFilesDir(null), "follow.log");
        if (route.isEmpty() && mode.length() == 0) {
            loadRouteFile();
        }
        AmapGuidance.start(this);
        // 行驶中改速度 / 停止：动态注册，不依赖后台启动服务（Android 12+ 会拦）
        controlReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent it) {
                try {
                    if (it == null) {
                        return;
                    }
                    if ("com.mockdrive.CONFIG".equals(it.getAction())) {
                        if (it.hasExtra("speed")) {
                            double s = Nums.d(it, "speed", speedKmh);
                            if (s > 0) {
                                speedKmh = clampSpeed(s);
                                notifyForeground(statusLine());
                                logEvent("speed -> " + Math.round(speedKmh));
                            }
                        }
                        if (it.hasExtra("heading")) {
                            double h = Nums.d(it, "heading", headingDeg);
                            headingDeg = h;
                            baseHeading = h;
                            logEvent("heading -> " + Math.round(h));
                        }
                    } else if ("com.mockdrive.STOP".equals(it.getAction())) {
                        stopSelf();
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "control receiver failed", t);
                }
            }
        };
        IntentFilter cf = new IntentFilter("com.mockdrive.CONFIG");
        cf.addAction("com.mockdrive.STOP");
        try {
            registerReceiver(controlReceiver, cf);
        } catch (Throwable t) {
            Log.w(TAG, "register control receiver failed", t);
        }
        notifyForeground("就绪");
        if (!ensureProvider()) {
            Log.e(TAG, "provider failed");
            stopSelf();
        }
    }

    private BroadcastReceiver controlReceiver;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (intent.hasExtra("speed")) {
                double s = Nums.d(intent, "speed", speedKmh);
                if (s > 0) {
                    speedKmh = clampSpeed(s);
                    notifyForeground(statusLine());
                }
            }
            if (intent.hasExtra("mode")) {
                configure(intent);
                notifyForeground(statusLine());
            }
        }
        if (!running) {
            running = true;
            lastTickMs = 0;
            DriveStatus.running = true;
            DriveStatus.mode = mode;
            handler.post(tick);
        }
        return START_STICKY;
    }

    private static double clampSpeed(double kmh) {
        return Math.max(1.0, Math.min(160.0, kmh));
    }

    private void configure(Intent it) {
        String m = it.getStringExtra("mode");
        if (m == null) {
            m = "fixed";
        }
        mode = m;
        DriveStatus.mode = m;
        route.clear();
        segIndex = 0;
        stopAtEnd = true;

        if ("fixed".equals(m)) {
            double la = Nums.d(it, "lat", START_LAT);
            double lo = Nums.d(it, "lon", START_LON);
            route.add(new double[]{la, lo, 0});
            source = "固定点 " + fmt(la) + "," + fmt(lo);
        } else if ("line".equals(m) || "free".equals(m) || "random".equals(m)) {
            double la = Nums.d(it, "lat", Double.NaN);
            double lo = Nums.d(it, "lon", Double.NaN);
            double hd = Nums.d(it, "heading", Double.NaN);
            if (Math.abs(la) < 0.01 || Math.abs(lo) < 0.01) {
                la = Double.NaN;
                lo = Double.NaN;
            }
            boolean useSystem = it.getBooleanExtra("reset", false);
            try {
                useSystem = useSystem || getSharedPreferences("mock", MODE_PRIVATE)
                        .getBoolean("useSystemStart", true);
            } catch (Throwable ignore) {
            }
            /* 优先用系统当前定位（雷电9 改的定位 / 车机 GPS）：
               先摘掉我们自己的模拟 provider，否则读到的永远是上次的模拟点。 */
            if (useSystem && (Double.isNaN(la) || Double.isNaN(lo))) {
                try {
                    lm.setTestProviderEnabled(android.location.LocationManager.GPS_PROVIDER, false);
                    lm.removeTestProvider(android.location.LocationManager.GPS_PROVIDER);
                } catch (Throwable ignore) {
                }
                android.location.Location best = null;
                for (String p : new String[]{
                        android.location.LocationManager.GPS_PROVIDER,
                        android.location.LocationManager.NETWORK_PROVIDER,
                        android.location.LocationManager.PASSIVE_PROVIDER}) {
                    try {
                        android.location.Location l = lm.getLastKnownLocation(p);
                        if (l != null && (best == null || l.getTime() > best.getTime())) {
                            best = l;
                        }
                    } catch (Throwable ignore) {
                    }
                }
                if (best != null) {
                    la = best.getLatitude();
                    lo = best.getLongitude();
                    if (Double.isNaN(hd) && best.hasBearing()) {
                        hd = best.getBearing();
                    }
                    logEvent("start from system location " + fmt(la) + "," + fmt(lo));
                }
                ensureProvider();
            }
            if (Double.isNaN(la) || Double.isNaN(lo)) {
                try {
                    android.content.SharedPreferences sp =
                            getSharedPreferences("mock", MODE_PRIVATE);
                    double pl = sp.getFloat("lastLat", 0f);
                    double pn = sp.getFloat("lastLon", 0f);
                    if (Math.abs(pl) > 0.01 && Math.abs(pn) > 0.01) {
                        la = pl;
                        lo = pn;
                        if (Double.isNaN(hd)) {
                            hd = sp.getFloat("lastHeading", 90f);
                        }
                    }
                } catch (Throwable t) {
                }
            }
            if (Double.isNaN(la) || Double.isNaN(lo)) {
                android.location.Location cur = null;
                try {
                    cur = lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                } catch (Throwable t) {
                }
                if (cur == null) {
                    try {
                        cur = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
                    } catch (Throwable t) {
                    }
                }
                if (cur == null) {
                    try {
                        cur = lm.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER);
                    } catch (Throwable t) {
                    }
                }
                if (cur != null) {
                    la = cur.getLatitude();
                    lo = cur.getLongitude();
                    if (Double.isNaN(hd) && cur.hasBearing()) {
                        hd = cur.getBearing();
                    }
                }
            }
            if (Double.isNaN(la) || Double.isNaN(lo)) {
                la = START_LAT;
                lo = START_LON;
            }
            lat = la;
            lon = lo;
            headingDeg = Double.isNaN(hd) ? 90.0 : hd;
            baseHeading = headingDeg;
            if ("line".equals(m)) {
                source = "直线行驶 从 " + fmt(lat) + "," + fmt(lon)
                        + " 朝 " + Math.round(headingDeg) + "°";
            } else if ("random".equals(m)) {
                source = "随机行驶 从 " + fmt(lat) + "," + fmt(lon)
                        + " 朝 " + Math.round(headingDeg) + "°";
            } else {
                source = "自由巡航 从 " + fmt(lat) + "," + fmt(lon)
                        + " 朝 " + Math.round(headingDeg) + "°";
            }
            stopAtEnd = false;
        } else if ("follow".equals(m)) {
            double la = Nums.d(it, "lat", Double.NaN);
            double lo = Nums.d(it, "lon", Double.NaN);
            if (!Double.isNaN(la) && !Double.isNaN(lo)) {
                lat = la;
                lon = lo;
            } else {
                lat = START_LAT;
                lon = START_LON;
            }
            headingDeg = Nums.d(it, "heading", 0);
            baseHeading = headingDeg;
            probeIdx = -1;
            headingLocked = false;
            refSeg = -1;
            refRoute = -1;
            refStamp = 0;
            goodLat = lat;
            goodLon = lon;
            goodHeading = headingDeg;
            badCount = 0;
            turnMode = false;
            source = "跟随高德 " + fmt(lat) + "," + fmt(lon);
            stopAtEnd = false;
        } else {
            source = "路线文件";
        }

        if (!"follow".equals(m) && !route.isEmpty()) {
            lat = route.get(0)[0];
            lon = route.get(0)[1];
            if ("file".equals(m)) {
                double s = route.get(0)[2];
                if (s > 0) {
                    speedKmh = clampSpeed(s);
                }
            }
        }
        logEvent("configured: " + source + " speed=" + fmt(speedKmh));
        Log.i(TAG, "configured: " + source + " mode=" + mode + " speed=" + speedKmh);
    }

    private void loadRouteFile() {
        route.clear();
        File f = new File(getExternalFilesDir(null), "mockdrive_route.txt");
        if (!f.exists()) {
            f = new File("/sdcard/mockdrive_route.txt");
        }
        if (f.exists()) {
            try {
                BufferedReader r = new BufferedReader(new FileReader(f));
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (line.length() == 0 || line.startsWith("#")) {
                        continue;
                    }
                    String[] p = line.split(",");
                    if (p.length < 2) {
                        continue;
                    }
                    double la = Double.parseDouble(p[0].trim());
                    double lo = Double.parseDouble(p[1].trim());
                    double sp = p.length > 2 ? Double.parseDouble(p[2].trim()) : DEFAULT_SPEED_KMH;
                    route.add(new double[]{la, lo, sp});
                }
                r.close();
            } catch (Throwable t) {
                Log.e(TAG, "read route failed", t);
                route.clear();
            }
        }
        if (route.isEmpty()) {
            route.add(new double[]{START_LAT, START_LON, DEFAULT_SPEED_KMH});
            route.add(new double[]{END_LAT, END_LON, DEFAULT_SPEED_KMH});
            source = "内置路线";
            stopAtEnd = false;
        } else if (route.size() == 1) {
            source = "固定点(文件)";
            stopAtEnd = true;
        } else {
            source = "路线文件 " + route.size() + " 点";
            stopAtEnd = false;
        }
        lat = route.get(0)[0];
        lon = route.get(0)[1];
        segIndex = 0;
        mode = "file";
        DriveStatus.mode = "file";
    }

    // ------------------------------------------------------------------ 跟随高德

    private void freeStep(double dt) {
        double dist = (speedKmh / 3.6) * dt;
        if (dist > 0) {
            double rad = Math.toRadians(headingDeg);
            double dLat = (dist * Math.cos(rad)) / 111320.0;
            double cosLat = Math.cos(Math.toRadians(lat));
            double dLon = (dist * Math.sin(rad)) / (111320.0 * (Math.abs(cosLat) < 0.0001 ? 0.0001 : cosLat));
            lat += dLat;
            lon += dLon;
        }
        DriveStatus.speedKmh = speedKmh;
        DriveStatus.lat = lat;
        DriveStatus.lon = lon;
        DriveStatus.heading = headingDeg;
        DriveStatus.running = true;
        DriveStatus.info = "自由巡航 航向 " + Math.round(headingDeg) + "°";
        publish(speedKmh);
    }

    // ---- 直线行驶：从当前位置按当前航向直行（v263，去掉起终点坐标输入） ----
    private void lineStep(double dt) {
        freeStep(dt);
        DriveStatus.info = "直线行驶 航向 " + Math.round(headingDeg) + "°";
    }

    // ---- 随机行驶：每 3~8 秒随机转一次向，转向时按 30° 阶梯平滑过渡 ----
    private final java.util.Random rnd = new java.util.Random();
    private long nextTurnMs = 0;
    private double targetHeading = 0;
    private boolean randomInit = false;

    private void randomStep(double dt) {
        long now = SystemClock.elapsedRealtime();
        if (!randomInit) {
            randomInit = true;
            targetHeading = headingDeg;
            nextTurnMs = now + 3000 + (long) (rnd.nextDouble() * 5000);
        }
        if (now >= nextTurnMs) {
            // 随机 ±(20~85)°，偶尔掉头
            double delta = (rnd.nextDouble() * 2 - 1) * 85.0;
            if (rnd.nextDouble() < 0.08) {
                delta = 180.0;
            }
            targetHeading = (headingDeg + delta + 360.0) % 360.0;
            nextTurnMs = now + 3000 + (long) (rnd.nextDouble() * 5000);
            logEvent("random turn -> " + Math.round(targetHeading));
        }
        // 平滑逼近目标航向（每秒最多转 45°）
        double diff = ((targetHeading - headingDeg + 540.0) % 360.0) - 180.0;
        double maxTurn = 45.0 * dt;
        if (Math.abs(diff) <= maxTurn) {
            headingDeg = targetHeading;
        } else {
            headingDeg = (headingDeg + Math.signum(diff) * maxTurn + 360.0) % 360.0;
        }
        baseHeading = headingDeg;
        freeStep(dt);
        DriveStatus.heading = headingDeg;
        DriveStatus.info = "随机行驶 航向 " + Math.round(headingDeg) + "°";
    }

    private void followStep(double dt) {
        boolean nav = AmapGuidance.navigating();
        if (!nav) {
            DriveStatus.info = "等待高德导航数据…（先在高德里开始导航）";
            publish(0);
            return;
        }
        evaluateGuidance();

        // 到终点：停
        if (AmapGuidance.routeRemainDis >= 0 && AmapGuidance.routeRemainDis < 30) {
            running = false;
            DriveStatus.running = false;
            DriveStatus.info = "已到达终点";
            notifyForeground("已到达终点");
            logEvent("arrived");
            return;
        }

        // 搜索方向时降速，别把车甩出路线太远
        double v = speedKmh;
        if (!headingLocked) {
            v = Math.min(v, 20.0);
        } else if (AmapGuidance.segRemainDis >= 0 && AmapGuidance.segRemainDis < 40) {
            v = Math.min(v, 30.0);   // 快到诱导点，收一点速度
        }
        moveStep(v, dt);
        DriveStatus.speedKmh = v;
        DriveStatus.lat = lat;
        DriveStatus.lon = lon;
        DriveStatus.heading = headingDeg;
        DriveStatus.headingLocked = headingLocked;
        DriveStatus.probes = probeIdx;
        DriveStatus.info = String.format("导航中 %s | 剩余 %s | 到路口 %sm | 航向 %d° %s",
                AmapGuidance.curRoad,
                m2s(AmapGuidance.routeRemainDis),
                AmapGuidance.segRemainDis < 0 ? "?" : String.valueOf(AmapGuidance.segRemainDis),
                Math.round(headingDeg),
                headingLocked ? "" : "(搜索方向)");
        DriveStatus.running = true;
    }

    /** 每当收到新的高德引导样本，就用「剩余距离下降量 vs 期望行驶距离」判断当前航向对不对。 */
    private void evaluateGuidance() {
        long ts = AmapGuidance.stampMs;
        int seg = AmapGuidance.segRemainDis;
        int routeRemain = AmapGuidance.routeRemainDis;
        if (ts == refStamp) {
            return;
        }
        if (refStamp == 0) {
            refSeg = seg;
            refRoute = routeRemain;
            refStamp = ts;
            goodLat = lat;
            goodLon = lon;
            goodHeading = headingDeg;
            return;
        }
        double elapsed = (ts - refStamp) / 1000.0;
        if (elapsed <= 0 || elapsed > 10) {
            refStamp = ts;
            refSeg = seg;
            refRoute = routeRemain;
            return;
        }
        int dSeg = refSeg - seg;             // >0 前进，<0 后退
        int dRoute = refRoute - routeRemain; // >0 前进
        double expected = speedKmh / 3.6 * elapsed;
        double ratio = dRoute / Math.max(expected, 1.0);

        // 剩余距离暴涨 = 高德重新规划了路线（我们偏航了）
        if (dRoute < -80) {
            long nowMs = SystemClock.elapsedRealtime();
            if (nowMs - lastRerouteLogMs > 3000) {
                logEvent(String.format("REROUTE? dRoute=%d expected=%.0f seg=%d route=%d heading=%.0f probe=%d locked=%b",
                        dRoute, expected, seg, routeRemain, headingDeg, probeIdx, headingLocked));
                lastRerouteLogMs = nowMs;
            }
            if (headingLocked) {
                headingLocked = false;
                baseHeading = headingDeg;
                probeIdx = -1;
            }
            refSeg = seg;
            refRoute = routeRemain;
            refStamp = ts;
            return;
        }

        boolean maneuver = seg > refSeg + 40 && refSeg < 80;      // 跨过一个诱导点，到了下一段
        boolean frozen = dRoute == 0 && dSeg == 0 && expected > 4; // 高德卡住/正在重算，读数不动
        boolean ok = !frozen && ratio >= 0.45 && ratio <= 1.6;

        logEvent(String.format("guide dt=%.1f dSeg=%d dRoute=%d expected=%.0f ratio=%.2f ok=%b man=%b frozen=%b heading=%.0f probe=%d bad=%d seg=%d route=%d icon=%d next=%s road=%s",
                elapsed, dSeg, dRoute, expected, ratio, ok, maneuver, frozen, headingDeg,
                probeIdx, badCount, seg, routeRemain, AmapGuidance.newIcon, AmapGuidance.nextRoad, AmapGuidance.curRoad));

        if (ok) {
            goodLat = lat;
            goodLon = lon;
            goodHeading = headingDeg;
            headingLocked = true;
            badCount = 0;
            probeIdx = -1;
            baseHeading = headingDeg;
            turnMode = false;
        } else {
            headingLocked = false;
            badCount++;
            if (maneuver) {
                // 刚过诱导点：下一段大概率是转 90°/匝道，优先试左右
                turnMode = true;
                baseHeading = headingDeg;
                probeIdx = -1;
            }
            if (badCount >= 3) {
                // 连续 3 次不对：回滚到上一个「读数是正常下降」的位置，换个方向再试
                lat = goodLat;
                lon = goodLon;
                baseHeading = goodHeading;
                probeIdx++;
                double[] arr = turnMode ? PROBE_TURN : PROBES;
                headingDeg = norm(baseHeading + arr[Math.floorMod(probeIdx, arr.length)]);
                badCount = 0;
                logEvent(String.format("ROLLBACK to %.6f,%.6f heading -> %.0f (probe=%d turnMode=%b)",
                        lat, lon, headingDeg, probeIdx, turnMode));
                // 重置参考：下个样本重新比
                refSeg = -1;
                refRoute = -1;
                refStamp = 0;
                return;
            } else {
                probeIdx++;
                double[] arr = turnMode ? PROBE_TURN : PROBES;
                headingDeg = norm(baseHeading + arr[Math.floorMod(probeIdx, arr.length)]);
            }
        }
        refSeg = seg;
        refRoute = routeRemain;
        refStamp = ts;
    }

    // ------------------------------------------------------------------ 其它模式

    private void routeStep(double dt) {
        double currentSpeed;
        if (route.size() == 1) {
            lat = route.get(0)[0];
            lon = route.get(0)[1];
            currentSpeed = 0;
        } else {
            if (segIndex >= route.size() - 1) {
                if (stopAtEnd) {
                    running = false;
                    DriveStatus.running = false;
                    DriveStatus.info = "已到达终点";
                    notifyForeground("已到达终点");
                    logEvent("route finished");
                    return;
                }
                segIndex = 0;
            }
            double[] from = route.get(segIndex);
            double[] to = route.get(segIndex + 1);
            currentSpeed = speedKmh > 0 ? speedKmh : (from[2] > 0 ? from[2] : DEFAULT_SPEED_KMH);

            double remainLat = to[0] - lat;
            double remainLon = to[1] - lon;
            double mPerDegLat = 111320.0;
            double mPerDegLon = 111320.0 * Math.cos(Math.toRadians(lat));
            double remainM = Math.hypot(remainLat * mPerDegLat, remainLon * mPerDegLon);
            double stepM = currentSpeed / 3.6 * dt;

            headingDeg = Math.toDegrees(Math.atan2(remainLon * mPerDegLon, remainLat * mPerDegLat));
            if (remainM <= stepM) {
                lat = to[0];
                lon = to[1];
                segIndex++;
            } else {
                double r = stepM / remainM;
                lat += remainLat * r;
                lon += remainLon * r;
            }
        }
        DriveStatus.speedKmh = currentSpeed;
        DriveStatus.lat = lat;
        DriveStatus.lon = lon;
        DriveStatus.heading = headingDeg;
        DriveStatus.headingLocked = true;
        DriveStatus.info = "行驶中 " + (segIndex + 1) + "/" + route.size();
        DriveStatus.running = true;
        publish(currentSpeed);
    }

    private void moveStep(double vKmh, double dt) {
        double dist = vKmh / 3.6 * dt;
        double rad = Math.toRadians(headingDeg);
        double mPerDegLat = 111320.0;
        double mPerDegLon = 111320.0 * Math.cos(Math.toRadians(lat));
        lat += dist * Math.cos(rad) / mPerDegLat;
        lon += dist * Math.sin(rad) / mPerDegLon;
        publish(vKmh);
    }

    private void publish(double vKmh) {
        try {
            android.content.SharedPreferences sp = getSharedPreferences("mock", MODE_PRIVATE);
            sp.edit().putFloat("lastLat", (float) lat)
                    .putFloat("lastLon", (float) lon)
                    .putFloat("lastHeading", (float) headingDeg).apply();
        } catch (Throwable t) {
        }
        try {
            Location loc = new Location(LocationManager.GPS_PROVIDER);
            loc.setLatitude(lat);
            loc.setLongitude(lon);
            loc.setAltitude(20);
            loc.setAccuracy(3f);
            loc.setSpeed((float) (vKmh / 3.6));
            loc.setBearing((float) headingDeg);
            loc.setTime(System.currentTimeMillis());
            loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            Bundle b = new Bundle();
            b.putInt("satellites", 12);
            loc.setExtras(b);
            lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);
        } catch (Throwable t) {
            Log.e(TAG, "setTestProviderLocation failed", t);
        }
    }

    private boolean ensureProvider() {
        try {
            if (lm == null) {
                return false;
            }
            try {
                lm.removeTestProvider(LocationManager.GPS_PROVIDER);
            } catch (Throwable ignore) {
            }
            lm.addTestProvider(LocationManager.GPS_PROVIDER,
                    false, false, false, false, true, true, true, 1, 1);
            lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "ensureProvider failed: " + t);
            return false;
        }
    }

    private static double norm(double deg) {
        double d = deg % 360.0;
        return d < 0 ? d + 360.0 : d;
    }

    private static double haversine(double la1, double lo1, double la2, double lo2) {
        double R = 6371000.0;
        double dLa = Math.toRadians(la2 - la1);
        double dLo = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dLa / 2) * Math.sin(dLa / 2)
                + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2))
                * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return 2 * R * Math.asin(Math.sqrt(a));
    }

    private static String m2s(int m) {
        if (m < 0) {
            return "?";
        }
        if (m >= 1000) {
            return String.format(java.util.Locale.US, "%.1fkm", m / 1000.0);
        }
        return m + "m";
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private String statusLine() {
        return "模拟行驶中 · " + mode + " · " + Math.round(speedKmh) + "km/h";
    }

    private void logEvent(String s) {
        Log.i(TAG, s);
        try {
            if (logFile == null) {
                return;
            }
            if (logFile.length() > 512 * 1024) {
                File old = new File(logFile.getParentFile(), "follow.old.log");
                if (old.exists()) {
                    old.delete();
                }
                logFile.renameTo(old);
            }
            FileOutputStream out = new FileOutputStream(logFile, true);
            out.write((System.currentTimeMillis() + " " + s + "\n").getBytes("UTF-8"));
            out.close();
        } catch (Throwable ignore) {
        }
    }

    private void notifyForeground(String text) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CH) == null) {
                nm.createNotificationChannel(
                        new NotificationChannel(CH, "模拟行驶", NotificationManager.IMPORTANCE_LOW));
            }
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        startForeground(NOTI, b.setContentTitle("模拟行驶")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .build());
    }

    @Override
    public void onDestroy() {
        running = false;
        DriveStatus.running = false;
        AmapGuidance.stop(this);
        try {
            if (controlReceiver != null) {
                unregisterReceiver(controlReceiver);
                controlReceiver = null;
            }
        } catch (Throwable ignore) {
        }
        handler.removeCallbacks(tick);
        try {
            if (lm != null) {
                lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false);
                lm.removeTestProvider(LocationManager.GPS_PROVIDER);
            }
        } catch (Throwable ignore) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
