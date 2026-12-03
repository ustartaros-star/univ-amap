package com.mockdrive;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 模拟行驶控制台。
 *
 * 用法：
 *   1) 首次：设置 → 开发者选项 → 选择模拟位置信息应用 → 选本应用
 *   2) 填速度（km/h），选一种模式：
 *        · 直线行驶        —— 从当前位置按当前航向直行
 *        · 随机行驶        —— 从当前位置随机转向行驶
 *        · 路线文件        —— 跑 mockdrive_route.txt 里的折线
 *        · 跟随高德路线    —— 沿高德「当前导航路线」开（实验，需要高德正在导航）
 *   3) 运行中可随时改速度（输入新速度点「应用速度」或 +/- 按钮）
 */
public class MainActivity extends Activity {

    private EditText speed;
    private TextView status, amapStatus;
    private SharedPreferences sp;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences("mock", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 28, 36, 28);
        root.setBackgroundColor(Color.WHITE);
        scroll.addView(root);

        status = new TextView(this);
        status.setTextSize(15f);
        status.setTextColor(Color.parseColor("#333333"));
        status.setPadding(0, 0, 0, 10);
        root.addView(status);

        amapStatus = new TextView(this);
        amapStatus.setTextSize(15f);
        amapStatus.setTextColor(Color.parseColor("#0B6E4F"));
        amapStatus.setPadding(0, 0, 0, 14);
        root.addView(amapStatus);

        root.addView(label("速度（km/h）"));
        LinearLayout rowSpeed = new LinearLayout(this);
        rowSpeed.setOrientation(LinearLayout.HORIZONTAL);
        rowSpeed.setGravity(Gravity.CENTER_VERTICAL);
        speed = field("km/h", sp.getString("speed", "60"));
        rowSpeed.addView(speed, weight());
        Button minus = small("−10");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                bumpSpeed(-10);
            }
        });
        rowSpeed.addView(minus);
        Button plus = small("+10");
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                bumpSpeed(10);
            }
        });
        rowSpeed.addView(plus);
        root.addView(rowSpeed);

        android.widget.CheckBox useSys = new android.widget.CheckBox(this);
        useSys.setText("从系统当前定位开始（每次忽略上次位置）");
        useSys.setChecked(sp.getBoolean("useSystemStart", true));
        useSys.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                        sp.edit().putBoolean("useSystemStart", v).apply();
                    }
                });
        root.addView(useSys);

        Button freeBtn = new Button(this);
        freeBtn.setText("自由巡航（从当前位置往前）");
        freeBtn.setAllCaps(false);
        freeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, DriveService.class);
                i.putExtra("mode", "free");
                i.putExtra("speed", num(speed, 60));
                startService(i);
                status.setText("自由巡航：从当前位置持续前进 " + fmt(num(speed, 60)) + " km/h");
            }
        });
        root.addView(freeBtn);

        Button randomBtn = new Button(this);
        randomBtn.setText("随机行驶（随机转向）");
        randomBtn.setAllCaps(false);
        randomBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, DriveService.class);
                i.putExtra("mode", "random");
                i.putExtra("speed", num(speed, 60));
                startService(i);
                status.setText("随机行驶：" + fmt(num(speed, 60)) + " km/h，每隔几秒随机转向");
            }
        });
        root.addView(randomBtn);

        Button applySpeed = new Button(this);
        applySpeed.setText("应用速度（行驶中也能改）");
        applySpeed.setAllCaps(false);
        applySpeed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
                Intent i = new Intent(MainActivity.this, DriveService.class);
                i.putExtra("speed", num(speed, 60));
                startService(i);
                status.setText("速度已改为 " + fmt(num(speed, 60)) + " km/h");
            }
        });
        root.addView(applySpeed);

        Button follow = new Button(this);
        follow.setText("跟随高德当前导航路线（实验）");
        follow.setAllCaps(false);
        follow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
                Intent i = new Intent(MainActivity.this, DriveService.class);
                i.putExtra("mode", "follow");
                i.putExtra("speed", num(speed, 60));
                startService(i);
                status.setText("跟随模式：用高德实时引导数据自动找方向（先在高德里开始导航）");
            }
        });
        root.addView(follow);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        Button drive = new Button(this);
        drive.setText("直线行驶（从当前位置直行）");
        drive.setAllCaps(false);
        drive.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
                Intent i = new Intent(MainActivity.this, DriveService.class);
                i.putExtra("mode", "line");
                i.putExtra("speed", num(speed, 60));
                startService(i);
                status.setText("直线行驶：从当前位置按当前航向直行 " + fmt(num(speed, 60)) + " km/h");
            }
        });
        buttons.addView(drive, weight());

        Button file = new Button(this);
        file.setText("跑路线文件");
        file.setAllCaps(false);
        file.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
                Intent i = new Intent(MainActivity.this, DriveService.class);
                i.putExtra("mode", "file");
                i.putExtra("speed", num(speed, 60));
                startService(i);
                status.setText("跑 mockdrive_route.txt");
            }
        });
        buttons.addView(file, weight());
        root.addView(buttons);
        Button stop = new Button(this);
        stop.setText("停止");
        stop.setAllCaps(false);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, DriveService.class));
                status.setText("已停止。");
            }
        });
        root.addView(stop);

        TextView tip = new TextView(this);
        tip.setTextSize(13f);
        tip.setTextColor(Color.GRAY);
        tip.setPadding(0, 18, 0, 0);
        tip.setText("首次使用需在开发者选项里把「模拟位置信息应用」选成本应用。\n"
                + "「跟随高德路线」是实验模式：高德里先规划好路线并开始导航，"
                + "本应用会听高德的导航广播，用「到下一动作距离/剩余全程」的下降量"
                + "自动搜索并保持行驶方向；高速/主干道效果好，复杂城区可能偏航触发高德重算。\n"
                + "调试日志：/sdcard/Android/data/com.mockdrive/files/follow.log");
        root.addView(tip);

        setContentView(scroll);
        ask();
        ui.post(refresh);

        // 来自 StartReceiver / 外部 Intent 的启动参数
        handleExternal(getIntent());
        status.setText("就绪。定位权限：" + (granted() ? "已授予" : "未授予"));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleExternal(intent);
    }

    /** 处理外部（广播 / am start）带来的启动参数：直接启动 DriveService。 */
    private void handleExternal(Intent it) {
        try {
            if (it == null || !it.hasExtra("mode")) {
                return;
            }
            Intent svc = new Intent(this, DriveService.class);
            svc.putExtra("mode", it.getStringExtra("mode"));
            svc.putExtra("speed", Nums.d(it, "speed", 60));
            svc.putExtra("heading", Nums.d(it, "heading", 0));
            svc.putExtra("lat", Nums.d(it, "lat", 0));
            svc.putExtra("lon", Nums.d(it, "lon", 0));
            svc.putExtra("durationSec", Nums.l(it, "durationSec", 600));
            startService(svc);
            status.setText("已从外部启动：" + it.getStringExtra("mode")
                    + "  " + (int) Nums.d(it, "speed", 60) + " km/h");
        } catch (Throwable t) {
            status.setText("外部启动失败: " + t);
        }
    }

    private void bumpSpeed(int delta) {
        double s = Math.max(1, Math.min(160, num(speed, 60) + delta));
        speed.setText(String.valueOf((int) s));
        save();
        Intent i = new Intent(MainActivity.this, DriveService.class);
        i.putExtra("speed", s);
        startService(i);
        status.setText("速度 -> " + (int) s + " km/h");
    }

    private void refreshStatus() {
        StringBuilder sb = new StringBuilder();
        if (DriveStatus.running) {
            sb.append("运行中 [").append(DriveStatus.mode).append("] ")
                    .append(fmt(DriveStatus.speedKmh)).append(" km/h")
                    .append("  航向 ").append(Math.round(DriveStatus.heading)).append("°");
            if ("follow".equals(DriveStatus.mode)) {
                sb.append(DriveStatus.headingLocked ? "  已锁定" : "  搜索方向中");
            }
            sb.append("\n").append(DriveStatus.info);
        } else {
            sb.append("未运行");
        }
        status.setText(sb.toString());

        if (AmapGuidance.fresh(5000) && AmapGuidance.routeRemainDis >= 0) {
            amapStatus.setText(String.format("高德：%s | 剩余 %s | 到路口 %sm | 限速 %s | 服务区 %s %s",
                    AmapGuidance.curRoad,
                    AmapGuidance.routeRemainDis >= 1000
                            ? fmt(AmapGuidance.routeRemainDis / 1000.0) + "km"
                            : AmapGuidance.routeRemainDis + "m",
                    AmapGuidance.segRemainDis,
                    AmapGuidance.limitedSpeed > 0 ? AmapGuidance.limitedSpeed + "" : "-",
                    AmapGuidance.sapaName.length() > 0 ? AmapGuidance.sapaName : "-",
                    AmapGuidance.sapaDist > 0 ? AmapGuidance.sapaDist + "m" : ""));
        } else {
            amapStatus.setText("高德：暂无导航广播（先在高德里开始导航）");
        }
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(15f);
        v.setTextColor(Color.parseColor("#111111"));
        v.setPadding(0, 14, 0, 6);
        return v;
    }

    private Button small(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(13f);
        return b;
    }

    private EditText field(String hint, String def) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(def);
        e.setTextSize(15f);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, 12, 0);
        return lp;
    }

    private double num(EditText e, double def) {
        try {
            return Double.parseDouble(e.getText().toString().trim());
        } catch (Throwable t) {
            return def;
        }
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    private void save() {
        sp.edit()
                .putString("speed", speed.getText().toString())
                .apply();
    }

    private boolean granted() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void ask() {
        if (Build.VERSION.SDK_INT >= 23 && !granted()) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    "android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }
}
