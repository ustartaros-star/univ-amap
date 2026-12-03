package com.dsheta;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.FileReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Calendar;

/**
 * 大灯 → 高德日夜 联动服务。
 *
 * 必须运行在 android:process="com.wt.n2048"：
 * 本车机 CarService 只对名为 com.wt.n2048 的进程返回车辆属性。
 *
 * 读取：反射 android.car.Car#createCar(Context, ServiceConnection) →
 *       getCarManager("property") → getIntProperty(0x11400E10, 0)
 *       1=大灯开，0=关，-1=读不到（读不到时不动作）。
 *
 * 应用：向高德发标准广播 AUTONAVI_STANDARD_BROADCAST_RECV
 *       KEY_TYPE=10048, EXTRA_DAY_NIGHT_MODE: 0=自动 1=白天 2=夜间。
 *
 * 策略（每 1 秒评估一次）：
 *   1) 开启“强制夜间”且当前时间落在区间内 → 夜间（忽略大灯）；
 *   2) 否则开启“跟随大灯”且大灯状态可读 → 大灯开=夜间，关=白天；
 *   3) 否则 → 自动（0），仅在策略从“有”变“无”时发一次。
 * 变化时发送，此外每 RESEND_MS 重发一次，防止被高德刷回白天。
 */
public class LampBridgeService extends Service {

    private static final String TAG = "DshLamp";
    private static final String PKG = "com.autonavi.amapauto";
    private static final String ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV";
    private static final String ACTION_CFG = "com.dsheta.LAMP_CFG";
    private static final String ACTION_SIM = "com.dsheta.LAMP_SIM";
    private static final int KEY_TYPE_DAY_NIGHT = 10048;
    private static final int PID_HEADLAMP = 289410576;   /* 0x11400E10 */
    private static final long POLL_MS = 1000L;
    private static final long RESEND_MS = 20000L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private volatile Object propMgr;
    private volatile boolean connecting;
    private volatile long lastConnectAt;
    private int connectFailures;

    private volatile int lamp = -1;
    private volatile int lastLampLogged = Integer.MIN_VALUE;

    /* 配置（由主进程通过 com.dsheta.LAMP_CFG 下发，启动时也从 SharedPreferences 读一次） */
    private volatile boolean cfgLampFollow;
    private volatile boolean cfgForceNight;
    private volatile int cfgNightStart = 1050;   /* 17:30 */
    private volatile int cfgNightEnd = 480;      /* 08:00 */

    private int lastSentMode = Integer.MIN_VALUE;
    private long lastSentAt;

    private BroadcastReceiver cfgReceiver;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                pollOnce();
            } catch (Throwable t) {
                Log.w(TAG, "poll failed", t);
            }
            handler.postDelayed(this, POLL_MS);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (intent != null) {
                handleCommand(intent);
            }
        } catch (Throwable t) {
            Log.w(TAG, "start command failed", t);
        }
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "service start, process=" + currentProcessName());
        loadCfgFromPrefs();
        registerCfgReceiver();
        handler.post(tick);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        try {
            if (cfgReceiver != null) {
                unregisterReceiver(cfgReceiver);
            }
        } catch (Throwable ignore) {
        }
        Log.i(TAG, "service stop");
        super.onDestroy();
    }

    /* ---------------- 配置 ---------------- */

    private void loadCfgFromPrefs() {
        try {
            SharedPreferences sp = getSharedPreferences("dsh_eta_cfg", MODE_MULTI_PROCESS);
            cfgLampFollow = sp.getBoolean("dnLamp", false);
            cfgForceNight = sp.getBoolean("dnForce", false);
            cfgNightStart = sp.getInt("dnStart", 1050);
            cfgNightEnd = sp.getInt("dnEnd", 480);
            Log.i(TAG, "cfg loaded lampFollow=" + cfgLampFollow + " forceNight=" + cfgForceNight
                    + " start=" + fmt(cfgNightStart) + " end=" + fmt(cfgNightEnd));
        } catch (Throwable t) {
            Log.w(TAG, "load cfg failed", t);
        }
    }

    private void registerCfgReceiver() {
        try {
            cfgReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    try {
                        if (intent == null) {
                            return;
                        }
                        if (ACTION_SIM.equals(intent.getAction())) {
                            int v = intent.getIntExtra("lamp", -1);
                            Log.i(TAG, "SIM lamp=" + v);
                            setLamp(v);
                            return;
                        }
                        cfgLampFollow = intent.getBooleanExtra("lampFollow", cfgLampFollow);
                        cfgForceNight = intent.getBooleanExtra("forceNight", cfgForceNight);
                        cfgNightStart = intent.getIntExtra("nightStart", cfgNightStart);
                        cfgNightEnd = intent.getIntExtra("nightEnd", cfgNightEnd);
                        Log.i(TAG, "cfg upd lampFollow=" + cfgLampFollow
                                + " forceNight=" + cfgForceNight
                                + " start=" + fmt(cfgNightStart) + " end=" + fmt(cfgNightEnd));
                        // 配置变化后立即评估一次
                        lastSentMode = Integer.MIN_VALUE;
                    } catch (Throwable t) {
                        Log.w(TAG, "cfg receiver failed", t);
                    }
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(ACTION_CFG);
            f.addAction(ACTION_SIM);
            registerReceiver(cfgReceiver, f);
        } catch (Throwable t) {
            Log.w(TAG, "register cfg receiver failed", t);
        }
    }

    private void handleCommand(Intent intent) {
        String action = intent.getAction();
        if (ACTION_CFG.equals(action)) {
            cfgLampFollow = intent.getBooleanExtra("lampFollow", cfgLampFollow);
            cfgForceNight = intent.getBooleanExtra("forceNight", cfgForceNight);
            cfgNightStart = intent.getIntExtra("nightStart", cfgNightStart);
            cfgNightEnd = intent.getIntExtra("nightEnd", cfgNightEnd);
            lastSentMode = Integer.MIN_VALUE;
            Log.i(TAG, "cmd cfg lampFollow=" + cfgLampFollow + " forceNight=" + cfgForceNight);
        }
    }

    /* ---------------- 轮询与决策 ---------------- */

    private void pollOnce() {
        if (propMgr == null) {
            connectAsync();
        } else {
            int v = readLamp();
            if (v >= 0 && v != lastLampLogged) {
                lastLampLogged = v;
                Log.i(TAG, "lamp=" + v + (v == 1 ? " (on)" : " (off)"));
            }
            if (v >= 0) {
                lamp = v;
            }
        }
        /* 强制时段策略不依赖大灯：即使读不到车（模拟器/无 CarService）也要执行 */
        applyPolicy();
    }

    private void setLamp(int v) {
        lamp = v;
        lastLampLogged = v;
        applyPolicy();
    }

    private void applyPolicy() {
        int mode = desiredMode();
        long now = SystemClock.elapsedRealtime();
        boolean changed = mode != lastSentMode;
        boolean due = now - lastSentAt >= RESEND_MS;
        if (!changed && !due) {
            return;
        }
        if (mode == 0 && lastSentMode == 0 && !changed) {
            return;  /* 无策略时不要反复发 0 */
        }
        send(mode);
        lastSentMode = mode;
        lastSentAt = now;
    }

    /**
     * 0=自动 1=白天 2=夜间
     */
    private int desiredMode() {
        int nowMin = minutesNow();
        if (cfgForceNight && inWindow(nowMin, cfgNightStart, cfgNightEnd)) {
            return 2;
        }
        if (cfgLampFollow && lamp >= 0) {
            return lamp == 1 ? 2 : 1;
        }
        return 0;
    }

    private static boolean inWindow(int now, int start, int end) {
        if (start == end) {
            return false;
        }
        if (start < end) {
            return now >= start && now < end;
        }
        return now >= start || now < end;
    }

    private static int minutesNow() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    private static String fmt(int minutes) {
        int m = ((minutes % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    private void send(int mode) {
        try {
            Intent intent = new Intent(ACTION_RECV);
            intent.setPackage(PKG);
            intent.putExtra("KEY_TYPE", KEY_TYPE_DAY_NIGHT);
            intent.putExtra("EXTRA_DAY_NIGHT_MODE", mode);
            sendBroadcast(intent);
            Log.i(TAG, "daynight -> " + (mode == 2 ? "night(2)" : mode == 1 ? "day(1)" : "auto(0)")
                    + " (lamp=" + lamp + " force=" + cfgForceNight
                    + " win=" + fmt(cfgNightStart) + "-" + fmt(cfgNightEnd) + ")");
        } catch (Throwable t) {
            Log.w(TAG, "broadcast failed", t);
        }
    }

    /* ---------------- android.car 反射 ---------------- */

    private void connectAsync() {
        if (connecting) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long minGap = Math.min(15000L, 1000L << Math.min(connectFailures, 4));
        if (lastConnectAt != 0 && now - lastConnectAt < minGap) {
            return;
        }
        lastConnectAt = now;
        connecting = true;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Class<?> carCls = Class.forName("android.car.Car");
                    Object car = createCar(carCls, app);
                    if (car == null) {
                        throw new IllegalStateException("createCar null");
                    }
                    carRef = car;
                    try {
                        carCls.getMethod("connect").invoke(car);
                    } catch (Throwable ignore) {
                    }
                    Class<?> propCls = null;
                    try {
                        propCls = Class.forName("android.car.hardware.property.CarPropertyManager");
                    } catch (Throwable ignore) {
                    }
                    if (propCls == null) {
                        propCls = Class.forName("android.car.CarPropertyManager");
                    }
                    String serviceName = "property";
                    try {
                        Object f = carCls.getField("PROPERTY_SERVICE").get(null);
                        if (f instanceof String) {
                            serviceName = (String) f;
                        }
                    } catch (Throwable ignore) {
                    }
                    Method getMgr = carCls.getMethod("getCarManager", String.class);
                    Object mgr = null;
                    for (int i = 0; i < 30 && mgr == null; i++) {
                        try {
                            mgr = getMgr.invoke(car, serviceName);
                        } catch (Throwable ignore) {
                        }
                        if (mgr == null) {
                            Thread.sleep(500L);
                        }
                    }
                    if (mgr == null) {
                        throw new IllegalStateException("getCarManager(" + serviceName + ") null");
                    }
                    propMgr = mgr;
                    connectFailures = 0;
                    Log.i(TAG, "car connected: " + mgr.getClass().getName());
                } catch (Throwable t) {
                    connectFailures++;
                    Log.w(TAG, "car connect failed (" + connectFailures + "): " + t);
                } finally {
                    connecting = false;
                }
            }
        }, "DshLampConnect").start();
    }

    private Object createCar(Class<?> carCls, Context context) {
        Handler mainHandler = null;
        try {
            mainHandler = new Handler(Looper.getMainLooper());
        } catch (Throwable ignore) {
        }
        Object conn = makeServiceConnection();
        for (Method m : carCls.getMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !"createCar".equals(m.getName())
                    || m.getReturnType() == Void.TYPE) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 2) {
                continue;
            }
            boolean hasConn = false;
            for (Class<?> c : pt) {
                if (c.isInstance(conn)) {
                    hasConn = true;
                }
            }
            if (!hasConn) {
                continue;
            }
            Object[] args = new Object[pt.length];
            boolean ok = true;
            for (int i = 0; i < pt.length; i++) {
                Class<?> c = pt[i];
                if (c.isInstance(conn)) {
                    args[i] = conn;
                } else if (Context.class.isAssignableFrom(c)) {
                    args[i] = context;
                } else if (c == Handler.class) {
                    args[i] = mainHandler;
                } else if (c == Long.TYPE) {
                    args[i] = 8000L;
                } else if (c == Integer.TYPE) {
                    args[i] = 8000;
                } else if (c == Boolean.TYPE) {
                    args[i] = Boolean.FALSE;
                } else if (c.isPrimitive()) {
                    ok = false;
                    break;
                } else {
                    args[i] = null;
                }
            }
            if (!ok) {
                continue;
            }
            try {
                Object car = m.invoke(null, args);
                if (car != null) {
                    Log.i(TAG, "createCar via " + m.toGenericString());
                    return car;
                }
            } catch (Throwable ignore) {
            }
        }
        return null;
    }

    private Object makeServiceConnection() {
        try {
            Class<?> connCls = Class.forName("android.content.ServiceConnection");
            return Proxy.newProxyInstance(connCls.getClassLoader(), new Class<?>[]{connCls},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            String name = method.getName();
                            if ("onServiceConnected".equals(name)) {
                                Log.i(TAG, "car service connected");
                                final Object car = LampBridgeService.this.carRef;
                                if (car != null) {
                                    new Thread(new Runnable() {
                                        @Override
                                        public void run() {
                                            onCarReady(car);
                                        }
                                    }, "DshLampReady").start();
                                }
                            } else if ("onServiceDisconnected".equals(name)) {
                                Log.i(TAG, "car service disconnected");
                                propMgr = null;
                            }
                            return proxyDefault(proxy, method);
                        }
                    });
        } catch (Throwable t) {
            Log.w(TAG, "makeServiceConnection failed", t);
            return null;
        }
    }

    private volatile Object carRef;

    private void onCarReady(Object car) {
        try {
            String serviceName = "property";
            try {
                Object f = car.getClass().getField("PROPERTY_SERVICE").get(null);
                if (f instanceof String) {
                    serviceName = (String) f;
                }
            } catch (Throwable ignore) {
            }
            Method getMgr = car.getClass().getMethod("getCarManager", String.class);
            Object mgr = null;
            for (int i = 0; i < 24 && mgr == null; i++) {
                try {
                    mgr = getMgr.invoke(car, serviceName);
                } catch (Throwable ignore) {
                }
                if (mgr == null) {
                    Thread.sleep(500L);
                }
            }
            if (mgr == null) {
                Log.w(TAG, "onCarReady: getCarManager null");
                return;
            }
            propMgr = mgr;
            Log.i(TAG, "onCarReady: manager=" + mgr.getClass().getName());
            pollOnce();
        } catch (Throwable t) {
            Log.w(TAG, "onCarReady failed", t);
        }
    }

    private int readLamp() {
        Object mgr = propMgr;
        if (mgr == null) {
            return -1;
        }
        try {
            Object v = mgr.getClass().getMethod("getIntProperty", Integer.TYPE, Integer.TYPE)
                    .invoke(mgr, PID_HEADLAMP, 0);
            if (v instanceof Integer) {
                return (Integer) v;
            }
        } catch (Throwable ignore) {
        }
        try {
            Object v = mgr.getClass().getMethod("getIntProperty", Integer.TYPE)
                    .invoke(mgr, PID_HEADLAMP);
            if (v instanceof Integer) {
                return (Integer) v;
            }
        } catch (Throwable ignore) {
        }
        return -1;
    }

    private static Object proxyDefault(Object proxy, Method method) {
        String name = method.getName();
        if ("hashCode".equals(name)) {
            return System.identityHashCode(proxy);
        }
        if ("equals".equals(name)) {
            return false;
        }
        if ("toString".equals(name)) {
            return "DshLampConn";
        }
        Class<?> rt = method.getReturnType();
        if (rt == Void.TYPE) {
            return null;
        }
        if (rt == Boolean.TYPE) {
            return Boolean.FALSE;
        }
        if (rt == Integer.TYPE) {
            return 0;
        }
        if (rt == Long.TYPE) {
            return 0L;
        }
        if (rt == Float.TYPE) {
            return 0f;
        }
        if (rt == Double.TYPE) {
            return 0d;
        }
        if (rt == Short.TYPE) {
            return (short) 0;
        }
        if (rt == Byte.TYPE) {
            return (byte) 0;
        }
        if (rt == Character.TYPE) {
            return (char) 0;
        }
        return null;
    }

    private String currentProcessName() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/self/cmdline"));
            String line = r.readLine();
            r.close();
            return line == null ? "" : line.trim();
        } catch (Throwable ignore) {
            return "";
        }
    }
}
