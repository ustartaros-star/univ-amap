package com.dsheta.tuner;

/* v50: 新增「全程路况」组件页（XY/W/H + 车标背景/前景色 + 显示/恢复默认） */

/* v49: 左侧顶部常驻「一键隐藏组件（不绘制）」按钮（黑字） + 恢复绘制 */

/* v46: 每个组件名下方加红字功能说明（字号 19sp，标题 24sp） */

/* v45: 车道条更名"车道指引"；「恢复默认」一键恢复车道指引全部默认 */

/* v44: 其它设置新增「诊断：崩溃排查」面板（跳过 native 钩子 A/B） */

/* v40: 限速/服务区面板颜色滑杆实时刷新预览块 */

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * 高德仪表调参：左右布局。
 *   左侧：组件菜单（ETA、导航卡；后续继续追加），可滚动；
 *   右侧：所选组件的可调参数（位置/缩放 + 透明度/前景色/背景色）+ 操作按钮，可滚动。
 */
public class MainActivity extends Activity {

    private static final String CTRL_ACTION = "com.dsheta.ETA_CFG";
    private static final String STATE_ACTION = "com.dsheta.ETA_CFG_STATE";
    private static final String AMAP_PKG = "com.autonavi.amapauto";

    private static final int X_MAX = 1920;
    private static final int Y_MAX = 610;
    private static final int SCALE_MIN = 40;
    private static final int SCALE_MAX = 300;
    private static final int ALPHA_MAX = 100;
    private static final int RGB_MAX = 255;

    private static final String CMP_ETA = "ETA";
    private static final String CMP_NAV = "导航卡";
    private static final String CMP_LIM = "限速道路";
    private static final String CMP_LANE = "车道指引";
    private static final String CMP_TMC = "全程路况";
    private static final String CMP_OTHER = "其它设置";
    private static final String CMP_SRV = "服务区";

    private static final String[] CMP_NAMES = {"ETA", "导航卡", "服务区", "限速道路", "车道指引", "全程路况", "其它设置"};
    private static final boolean[] CMP_ENABLED = {true, true, true, true, true, true, true};

    private String selected = CMP_ETA;

    // 状态（与高德同步）
    private int etaX = 20, etaY = 110;
    private float etaScale = 1f;
    private int etaAlpha = 255, etaFg = 0xFFFFFFFF, etaBg = 0xFF3E3E3E;
    private int navX = 20, navY = 20;
    private float navScale = 1f;
    private int navAlpha = 255, navFg = 0xFFFFFFFF, navBg = 0xFF040406;
    private int limX = 960, limY = 520;
    private float limScale = 1f;
    private int limAlpha = 255, limFg = 0xFFFFFFFF, limBg = 0xFF0C0C10;
    private int srvX = 210, srvY = 330;
    private float srvScale = 1f;
    private android.widget.CheckBox cbSrvShow;
    private int srvAlpha = 255;
    private int srvFg = 0xFFFFFFFF;
    private int srvBg = 0xFF14684A;
    private boolean srvShow = true;
    private boolean etaShow = true;
    private boolean navShow = true;
    private boolean limShow = true;
    private int dpiMain = 0;
    private int dpiInst = 0;
    private int mapScale = 15;
    private int mapScaleMain = 15;
    /* v47：一键隐藏全部组件（不绘制） */
    private boolean overlayOff = false;
    private Button btnOverlayToggle;
    private TextView tvOverlayHint;
    private boolean laneShow = true;
    private int laneX = 660, laneY = 24;
    private float laneScale = 1f;
    private int laneAlpha = 255;
    private boolean laneBgCustom = false;
    private int laneBgR = 30, laneBgG = 99, laneBgB = 216;
    /* v39：车道指引前景色（箭头/分隔线，巡航与导航共用） */
    private int laneFgR = 255, laneFgG = 255, laneFgB = 255;
    private android.widget.CheckBox cbLaneShow, cbLaneBg;
    /* v50：全程路况条（XY/W/H + 车标背景/前景色） */
    private float DSH_TUNER_VIEW_NOW = -1f;
    private boolean tmcShow = true;
    private int tmcX = 48, tmcY = 79, tmcW = 24, tmcH = 452;
    private int tmcMarkBgR = 255, tmcMarkBgG = 255, tmcMarkBgB = 255;
    private int tmcMarkFgR = 43, tmcMarkFgG = 112, tmcMarkFgB = 255;
    private android.widget.CheckBox cbTmcShow;
    private SeekBar sbTmcX, sbTmcY, sbTmcW, sbTmcH;
    private SeekBar sbTmcBgR, sbTmcBgG, sbTmcBgB, sbTmcFgR, sbTmcFgG, sbTmcFgB;
    private TextView tvTmcX, tvTmcY, tvTmcW, tvTmcH;
    private TextView tvTmcBgR, tvTmcBgG, tvTmcBgB, tvTmcFgR, tvTmcFgG, tvTmcFgB;
    private View vTmcBgPreview, vTmcFgPreview;
    private boolean dnLamp = true;   /* 默认开启：跟随大灯 */
    private boolean dnForce = false;
    private int dnStart = 1050;
    private int dnEnd = 480;
    private android.widget.CheckBox cbDnLamp, cbDnForce;
    private Button btnNightStart, btnNightEnd;
    /* 第二轮：主屏视野锁定（比例尺/俯仰固定） */
    private boolean viewLock = false;
    private float viewLevel = 17f;
    private float viewPitch = -1f;
    private android.widget.CheckBox cbViewLock;
    private SeekBar sbViewLevel, sbViewPitch;
    private TextView tvViewLevel, tvViewPitch;
    /* 第三轮：副屏（仪表）视野锁定 */
    private boolean instLock = false;
    private int instLevel = 15;
    private float instPitch = -1f;
    private boolean redEdge = true;
    private android.widget.CheckBox cbRedEdge;
    /* v44：诊断（崩溃排查）——跳过某些 native 钩子，改后重启高德生效 */
    private boolean dbgNoLaneHook = false;
    private boolean dbgNoNaviHook = false;
    private boolean dbgNoIconHook = false;
    private android.widget.CheckBox cbDbgNoLane, cbDbgNoNavi, cbDbgNoIcon;
    private android.widget.CheckBox cbInstLock;
    private SeekBar sbInstLevel, sbInstPitch;
    private TextView tvInstLevel, tvInstPitch;
    private boolean restartRequested = false;
    private boolean syncing = false;
    private BroadcastReceiver restartRx;

    private LinearLayout menuBox;
    private LinearLayout contentBox;

    private SeekBar sbX, sbY, sbScale, sbAlpha;
    private SeekBar sbFgR, sbFgG, sbFgB, sbBgR, sbBgG, sbBgB;
    private TextView tvX, tvY, tvScale, tvAlpha;
    private TextView tvFgR, tvFgG, tvFgB, tvBgR, tvBgG, tvBgB;
    private View vFgPreview, vBgPreview;
    private TextView tvStatus;

    private boolean receiverRegistered = false;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !STATE_ACTION.equals(intent.getAction())) {
                return;
            }
            etaX = intent.getIntExtra("etaX", etaX);
            etaY = intent.getIntExtra("etaY", etaY);
            etaScale = intent.getFloatExtra("etaScale", etaScale);
            etaAlpha = intent.getIntExtra("etaAlpha", etaAlpha);
            etaFg = intent.getIntExtra("etaFg", etaFg);
            etaBg = intent.getIntExtra("etaBg", etaBg);
            navX = intent.getIntExtra("navX", navX);
            navY = intent.getIntExtra("navY", navY);
            navScale = intent.getFloatExtra("navScale", navScale);
            navAlpha = intent.getIntExtra("navAlpha", navAlpha);
            navFg = intent.getIntExtra("navFg", navFg);
            navBg = intent.getIntExtra("navBg", navBg);
            limX = intent.getIntExtra("limX", limX);
            limY = intent.getIntExtra("limY", limY);
            limScale = intent.getFloatExtra("limScale", limScale);
            limAlpha = intent.getIntExtra("limAlpha", limAlpha);
            limFg = intent.getIntExtra("limFg", limFg);
            limBg = intent.getIntExtra("limBg", limBg);
            srvX = intent.getIntExtra("srvX", srvX);
            srvY = intent.getIntExtra("srvY", srvY);
            srvScale = intent.getFloatExtra("srvScale", srvScale);
        srvAlpha = intent.getIntExtra("srvAlpha", srvAlpha);
        srvFg = intent.getIntExtra("srvFg", srvFg);
        srvBg = intent.getIntExtra("srvBg", srvBg);
        srvShow = intent.getBooleanExtra("srvShow", srvShow);
        etaShow = intent.getBooleanExtra("etaShow", etaShow);
        navShow = intent.getBooleanExtra("navShow", navShow);
        limShow = intent.getBooleanExtra("limShow", limShow);
        dpiMain = intent.getIntExtra("dpiMain", dpiMain);
        dpiInst = intent.getIntExtra("dpiInst", dpiInst);
        mapScale = intent.getIntExtra("inst", mapScale);
        mapScaleMain = intent.getIntExtra("main", mapScaleMain);
        instLevel = mapScale;
        instLock = intent.getBooleanExtra("instLock", instLock);
        instPitch = intent.getFloatExtra("instPitch", instPitch);
        redEdge = intent.getBooleanExtra("redEdge", redEdge);
        overlayOff = intent.getBooleanExtra("overlayOff", overlayOff);
        refreshOverlayToggle();
        dbgNoLaneHook = intent.getBooleanExtra("dbgNoLane", dbgNoLaneHook);
        dbgNoNaviHook = intent.getBooleanExtra("dbgNoNavi", dbgNoNaviHook);
        dbgNoIconHook = intent.getBooleanExtra("dbgNoIcon", dbgNoIconHook);
        laneShow = intent.getBooleanExtra("laneShow", laneShow);
        laneX = intent.getIntExtra("laneX", laneX);
        laneY = intent.getIntExtra("laneY", laneY);
        laneScale = intent.getFloatExtra("laneScale", laneScale);
        laneAlpha = intent.getIntExtra("laneAlpha", laneAlpha);
        int lbg = intent.getIntExtra("laneBg", 0);
        laneBgCustom = (lbg != 0);
        if (laneBgCustom) {
            laneBgR = (lbg >> 16) & 0xFF;
            laneBgG = (lbg >> 8) & 0xFF;
            laneBgB = lbg & 0xFF;
        }
        tmcShow = intent.getBooleanExtra("tmcShow", tmcShow);
        tmcX = intent.getIntExtra("tmcX", tmcX);
        tmcY = intent.getIntExtra("tmcY", tmcY);
        tmcW = intent.getIntExtra("tmcW", tmcW);
        tmcH = intent.getIntExtra("tmcH", tmcH);
        int tbg = intent.getIntExtra("tmcMarkBg", 0xFFFFFFFF);
        tmcMarkBgR = (tbg >> 16) & 0xFF;
        tmcMarkBgG = (tbg >> 8) & 0xFF;
        tmcMarkBgB = tbg & 0xFF;
        int tfg = intent.getIntExtra("tmcMarkFg", 0xFF2B70FF);
        tmcMarkFgR = (tfg >> 16) & 0xFF;
        tmcMarkFgG = (tfg >> 8) & 0xFF;
        tmcMarkFgB = tfg & 0xFF;
        int lfg = intent.getIntExtra("laneFg", 0xFFFFFFFF);
        laneFgR = (lfg >> 16) & 0xFF;
        laneFgG = (lfg >> 8) & 0xFF;
        laneFgB = lfg & 0xFF;
        dnLamp = intent.getBooleanExtra("lampFollow", dnLamp);
        dnForce = intent.getBooleanExtra("forceNight", dnForce);
        dnStart = intent.getIntExtra("nightStart", dnStart);
        dnEnd = intent.getIntExtra("nightEnd", dnEnd);
        viewLock = intent.getBooleanExtra("viewLock", viewLock);
        viewLevel = intent.getFloatExtra("viewLevel", viewLevel);
        viewPitch = intent.getFloatExtra("viewPitch", viewPitch);
        float viewNow = intent.getFloatExtra("viewNow", -1f);
            refreshSliders();
            if (viewNow >= 0) {
                DSH_TUNER_VIEW_NOW = viewNow;
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String want = getIntent() == null ? null : getIntent().getStringExtra("select");
        if (want != null) {
            for (String n : CMP_NAMES) {
                if (n.equals(want)) {
                    selected = n;
                    break;
                }
            }
        }
        setContentView(buildUi());
        selectComponent(selected);
        query();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!receiverRegistered) {
            registerReceiver(stateReceiver, new IntentFilter(STATE_ACTION));
            receiverRegistered = true;
        }
        query();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiverRegistered) {
            try {
                unregisterReceiver(stateReceiver);
            } catch (Throwable ignore) {
            }
            receiverRegistered = false;
        }
    }

    // ---------- 布局 ----------

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(0xFF0F1216);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setBackgroundColor(0xFF161A20);
        left.setPadding(dp(10), dp(14), dp(10), dp(14));
        root.addView(left, new LinearLayout.LayoutParams(dp(230),
                LinearLayout.LayoutParams.MATCH_PARENT));

        TextView appTitle = text("高德仪表调参", 19, 0xFFFFFFFF, true);
        appTitle.setPadding(dp(6), 0, 0, dp(12));
        left.addView(appTitle);
        /* v48：左侧顶部常驻「一键隐藏组件（不绘制）」按钮（投屏/巡航时省资源） */
        btnOverlayToggle = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                overlayOff = !overlayOff;
                sendHideAll();
                refreshOverlayToggle();
            }
        });
        left.addView(btnOverlayToggle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        tvOverlayHint = text("隐藏后全部组件不绘制（投屏/巡航时省资源），再点恢复",
                11, 0xFF8A93A0, false);
        tvOverlayHint.setPadding(dp(4), dp(6), dp(4), 0);
        left.addView(tvOverlayHint);
        refreshOverlayToggle();

        TextView menuLabel = text("组件", 12, 0xFF7A8391, false);
        menuLabel.setPadding(dp(6), 0, 0, dp(6));
        left.addView(menuLabel);

        ScrollView menuScroll = new ScrollView(this);
        left.addView(menuScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        menuBox = new LinearLayout(this);
        menuBox.setOrientation(LinearLayout.VERTICAL);
        menuScroll.addView(menuBox);

        ScrollView rightScroll = new ScrollView(this);
        root.addView(rightScroll, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        contentBox.setPadding(dp(24), dp(16), dp(24), dp(16));
        rightScroll.addView(contentBox);

        buildMenu();
        return root;
    }

    private void buildMenu() {
        menuBox.removeAllViews();
        for (int i = 0; i < CMP_NAMES.length; i++) {
            final String name = CMP_NAMES[i];
            final boolean enabled = CMP_ENABLED[i];
            TextView item = text(enabled ? name : name + "（待开放）",
                    16, enabled ? 0xFFD6DCE5 : 0xFF6B7280, enabled);
            item.setPadding(dp(12), dp(12), dp(12), dp(12));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(10));
            if (name.equals(selected)) {
                bg.setColor(0xFF1D3550);
                item.setTextColor(0xFF6FB6FF);
            } else {
                bg.setColor(0x00000000);
            }
            item.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(6));
            item.setLayoutParams(lp);
            if (enabled) {
                item.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        selectComponent(name);
                    }
                });
            }
            menuBox.addView(item);
        }
    }

    private void selectComponent(String name) {
        selected = name;
        buildMenu();
        buildContent();
    }

    private void buildOtherContent() {
        TextView hint = text("副屏（仪表）视野通过高德外部屏协议设置，级别 0=最远（全国）、17=最近（街道）；"
                        + "主屏视野请用下方「主屏视野锁定」（可超过默认 17 级）。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        /* ---- 副屏（仪表）视野锁定：固定比例尺，导航/巡航中不被拉回 ---- */
        LinearLayout instLockBox = groupBox("副屏视野锁定（仪表）");
        TextView instHint = text("勾选后固定副屏地图比例尺与俯仰角（应用后在导航/巡航中保持，不被主屏/导航覆盖）。",
                13, 0xFF9FB3C8, false);
        instHint.setPadding(0, dp(2), 0, dp(8));
        instLockBox.addView(instHint);
        cbInstLock = new android.widget.CheckBox(this);
        cbInstLock.setText("启用副屏视野锁定（应用后导航/巡航中保持）");
        cbInstLock.setChecked(instLock);
        cbInstLock.setTextColor(0xFFE0E6F0);
        instLockBox.addView(cbInstLock);
            if (cbRedEdge != null) {
                cbRedEdge.setChecked(redEdge);
            }
            if (cbDbgNoLane != null) {
                cbDbgNoLane.setChecked(dbgNoLaneHook);
            }
            if (cbDbgNoNavi != null) {
                cbDbgNoNavi.setChecked(dbgNoNaviHook);
            }
            if (cbDbgNoIcon != null) {
                cbDbgNoIcon.setChecked(dbgNoIconHook);
            }
        tvInstLevel = new TextView(this);
        sbInstLevel = addSliderRow(instLockBox, "副屏比例尺级别（0~20，引擎上限20）", 0, 20, tvInstLevel);
        tvInstPitch = new TextView(this);
        sbInstPitch = addSliderRow(instLockBox, "副屏俯仰角（0=不强制；10~89，越大越平视/看得到远处天空）", 0, 89, tvInstPitch);
        contentBox.addView(instLockBox);

        /* ---- 超速红边呼吸光（副屏镜像） ---- */
        LinearLayout redEdgeBox = groupBox("超速红边呼吸光（副屏）");
        TextView redEdgeHint = text("导航/巡航中前方有电子眼且超速（超限速/超速20%+）时主屏会出现红色呼吸光；"
                + "勾选后副屏同步显示同样的红边呼吸光。", 13, 0xFF9FB3C8, false);
        redEdgeHint.setPadding(0, dp(2), 0, dp(8));
        redEdgeBox.addView(redEdgeHint);
        cbRedEdge = new android.widget.CheckBox(this);
        cbRedEdge.setText("启用副屏超速红边呼吸光（与主屏同步）");
        cbRedEdge.setChecked(redEdge);
        cbRedEdge.setTextColor(0xFFE0E6F0);
        redEdgeBox.addView(cbRedEdge);
        contentBox.addView(redEdgeBox);

        /* ---- v44 诊断：崩溃排查（跳过部分 native 钩子） ---- */
        LinearLayout dbgBox = groupBox("诊断：崩溃排查（实验）");
        TextView dbgHint = text("高德偶发崩溃时，打开检查后 /sdcard/nvalogs/crash_native.log 会记录"
                + "崩溃信号、线程、pc 所在库+偏移和最近操作（面包屑）。\n"
                + "下面三项用于隔离排查：勾选后重启高德，不再安装对应 native 钩子。"
                + "逐项切换、跑同样的导航场景，就能判断是哪类钩子相关。",
                13, 0xFF9FB3C8, false);
        dbgHint.setPadding(0, dp(2), 0, dp(8));
        dbgBox.addView(dbgHint);
        cbDbgNoLane = new android.widget.CheckBox(this);
        cbDbgNoLane.setText("跳过车道硬信号钩子（车道指引改回内容驱动显隐）");
        cbDbgNoLane.setChecked(dbgNoLaneHook);
        cbDbgNoLane.setTextColor(0xFFE0E6F0);
        dbgBox.addView(cbDbgNoLane);
        cbDbgNoNavi = new android.widget.CheckBox(this);
        cbDbgNoNavi.setText("跳过导航开始/结束钩子（NaviSignal）");
        cbDbgNoNavi.setChecked(dbgNoNaviHook);
        cbDbgNoNavi.setTextColor(0xFFE0E6F0);
        dbgBox.addView(cbDbgNoNavi);
        cbDbgNoIcon = new android.widget.CheckBox(this);
        cbDbgNoIcon.setText("跳过导航卡图标映射钩子（IconMap 探针）");
        cbDbgNoIcon.setChecked(dbgNoIconHook);
        cbDbgNoIcon.setTextColor(0xFFE0E6F0);
        dbgBox.addView(cbDbgNoIcon);
        Button bDbg = button("应用诊断设置（重启高德生效）", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dbgNoLaneHook = cbDbgNoLane != null && cbDbgNoLane.isChecked();
                dbgNoNaviHook = cbDbgNoNavi != null && cbDbgNoNavi.isChecked();
                dbgNoIconHook = cbDbgNoIcon != null && cbDbgNoIcon.isChecked();
                sendDbgFlags();
            }
        });
        LinearLayout.LayoutParams dbgBp = new LinearLayout.LayoutParams(
                dp(420), LinearLayout.LayoutParams.WRAP_CONTENT);
        dbgBp.setMargins(0, dp(6), 0, dp(2));
        dbgBox.addView(bDbg, dbgBp);
        contentBox.addView(dbgBox);

        /* ---- 主屏视野锁定：固定比例尺/俯仰角（导航中不被自适应缩放拉回） ---- */
        LinearLayout viewLockBox = groupBox("主屏视野锁定（固定比例尺/俯仰角）");
        TextView viewHint = text("导航/巡航时主屏会随车速自动缩放；勾选后可固定比例尺"
                + "（级别越大越近，可超过默认 17）与俯仰角（角度越小越平视，能看到远处天空/道路更大）。",
                13, 0xFF9FB3C8, false);
        viewHint.setPadding(0, dp(2), 0, dp(8));
        viewLockBox.addView(viewHint);
        cbViewLock = new android.widget.CheckBox(this);
        cbViewLock.setText("启用主屏视野锁定（应用后导航/巡航中保持）");
        cbViewLock.setChecked(viewLock);
        cbViewLock.setTextColor(0xFFE0E6F0);
        viewLockBox.addView(cbViewLock);
        tvViewLevel = new TextView(this);
        sbViewLevel = addSliderRow(viewLockBox, "固定比例尺级别（5.0~20.0，引擎上限20）", 10, 40, tvViewLevel);
        tvViewPitch = new TextView(this);
        sbViewPitch = addSliderRow(viewLockBox, "固定俯仰角（0=不强制；10~89，越小越平视）", 0, 89, tvViewPitch);
        contentBox.addView(viewLockBox);

        /* ---- 日夜：跟随大灯（独立设置） ---- */
        LinearLayout dnLampBox = groupBox("日夜：跟随车辆大灯");
        cbDnLamp = new android.widget.CheckBox(this);
        cbDnLamp.setText("勾选后：大灯开启 → 夜间，大灯关闭 → 白天");
        cbDnLamp.setChecked(dnLamp);
        cbDnLamp.setTextColor(0xFFE0E6F0);
        dnLampBox.addView(cbDnLamp);
        contentBox.addView(dnLampBox);

        /* ---- 日夜：强制夜间时段（独立设置，勾选才生效） ---- */
        LinearLayout dnForceBox = groupBox("日夜：强制夜间时段");
        cbDnForce = new android.widget.CheckBox(this);
        cbDnForce.setText("勾选后：下列时间段内强制夜间（忽略大灯）");
        cbDnForce.setChecked(dnForce);
        cbDnForce.setTextColor(0xFFE0E6F0);
        dnForceBox.addView(cbDnForce);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        btnNightStart = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime(true);
            }
        });
        btnNightEnd = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime(false);
            }
        });
        timeRow.addView(btnNightStart, rowParams());
        timeRow.addView(btnNightEnd, rowParams());
        dnForceBox.addView(timeRow);

        Button bDnReset = button("日夜恢复默认（17:30–08:00，均不勾选）",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dnLamp = false;
                        dnForce = false;
                        dnStart = 1050;
                        dnEnd = 480;
                        if (cbDnLamp != null) {
                            cbDnLamp.setChecked(false);
                        }
                        if (cbDnForce != null) {
                            cbDnForce.setChecked(false);
                        }
                        updateDnButtons();
                        sendDayNight();
                    }
                });
        dnForceBox.addView(bDnReset, new LinearLayout.LayoutParams(
                dp(560), LinearLayout.LayoutParams.WRAP_CONTENT));
        contentBox.addView(dnForceBox);
        updateDnButtons();

        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    captureCurrent();
                }
                syncLabels();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        if (sbX != null) {
            sbX.setOnSeekBarChangeListener(l);
        }
        if (sbY != null) {
            sbY.setOnSeekBarChangeListener(l);
        }
        if (sbViewLevel != null) {
            sbViewLevel.setOnSeekBarChangeListener(l);
        }
        if (sbViewPitch != null) {
            sbViewPitch.setOnSeekBarChangeListener(l);
        }
        if (sbInstLevel != null) {
            sbInstLevel.setOnSeekBarChangeListener(l);
        }
        if (sbInstPitch != null) {
            sbInstPitch.setOnSeekBarChangeListener(l);
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                dp(420), LinearLayout.LayoutParams.WRAP_CONTENT);
        bp.setMargins(0, dp(4), 0, dp(4));
        Button bApply = button("应用（立即生效）", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captureCurrent();
                sendCfg("views");
                sendDayNight();
                sendInstLock();
                sendViewLock();
                sendRedEdgeCfg();
            }
        });
        Button bReset = button("视野恢复默认(15)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mapScale = 15;
                mapScaleMain = 15;
                instLevel = 15;
                instLock = false;
                instPitch = -1f;
                redEdge = true;
                dbgNoLaneHook = false;
                dbgNoNaviHook = false;
                dbgNoIconHook = false;
                viewLock = false;
                refreshSliders();
                sendCfg("views");
                sendInstLock();
                sendViewLock();
                sendRedEdgeCfg();
            }
        });
        Button bRead = button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        });
        buttons.addView(bApply, bp);
        buttons.addView(bReset, bp);
        buttons.addView(bRead, bp);
        contentBox.addView(buttons);
        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

    private void updateDnButtons() {
        if (btnNightStart != null) {
            btnNightStart.setText("夜间开始 " + fmtTime(dnStart));
        }
        if (btnNightEnd != null) {
            btnNightEnd.setText("夜间结束 " + fmtTime(dnEnd));
        }
    }

    private static String fmtTime(int minutes) {
        int m = ((minutes % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    private void pickTime(final boolean start) {
        int cur = start ? dnStart : dnEnd;
        new android.app.TimePickerDialog(this,
                new android.app.TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(android.widget.TimePicker view, int hourOfDay, int minute) {
                        if (start) {
                            dnStart = hourOfDay * 60 + minute;
                        } else {
                            dnEnd = hourOfDay * 60 + minute;
                        }
                        updateDnButtons();
                    }
                }, cur / 60, cur % 60, true).show();
    }

    private void sendDayNight() {
        try {
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "daynight");
            i.putExtra("lampFollow", cbDnLamp != null ? cbDnLamp.isChecked() : dnLamp);
            i.putExtra("forceNight", cbDnForce != null ? cbDnForce.isChecked() : dnForce);
            i.putExtra("nightStart", dnStart);
            i.putExtra("nightEnd", dnEnd);
            sendBroadcast(i);
            status("已应用日夜设置");
        } catch (Throwable t) {
            status("日夜发送失败：" + t);
        }
    }

    private void buildTmcContent() {
        TextView hint = text("全程路况条：样式与主屏右侧路况条一致（白色描边 + 分段路况色 + 底部圆形车标），"
                        + "车标随行程移动；仅在导航且路况数据有效时显示。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panelPos = groupBox("位置与大小（仪表副屏 1920x720）");
        tvTmcX = new TextView(this);
        sbTmcX = addSliderRow(panelPos, "X 偏移（px）", 0, X_MAX, tvTmcX);
        tvTmcY = new TextView(this);
        sbTmcY = addSliderRow(panelPos, "Y 偏移（px）", 0, Y_MAX, tvTmcY);
        tvTmcW = new TextView(this);
        sbTmcW = addSliderRow(panelPos, "宽度 W（px，主屏=24）", 4, 200, tvTmcW);
        tvTmcH = new TextView(this);
        sbTmcH = addSliderRow(panelPos, "高度 H（px，主屏=452）", 40, 610, tvTmcH);
        cbTmcShow = new android.widget.CheckBox(this);
        cbTmcShow.setText("显示全程路况条");
        cbTmcShow.setChecked(tmcShow);
        cbTmcShow.setTextColor(0xFFE0E6F0);
        panelPos.addView(cbTmcShow);
        contentBox.addView(panelPos);

        LinearLayout panelColor = groupBox("车标颜色（底部圆形车标）");
        panelColor.addView(text("车标背景色（圆形底）", 13, 0xFF8A93A0, false));
        vTmcBgPreview = colorPreview(0xFFFFFFFF);
        panelColor.addView(vTmcBgPreview, previewParams());
        tvTmcBgR = new TextView(this);
        sbTmcBgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvTmcBgR);
        tvTmcBgG = new TextView(this);
        sbTmcBgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvTmcBgG);
        tvTmcBgB = new TextView(this);
        sbTmcBgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvTmcBgB);
        panelColor.addView(text("车标前景色（箭头 / 顶部终点圆点）", 13, 0xFF8A93A0, false));
        vTmcFgPreview = colorPreview(0xFF2B70FF);
        panelColor.addView(vTmcFgPreview, previewParams());
        tvTmcFgR = new TextView(this);
        sbTmcFgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvTmcFgR);
        tvTmcFgG = new TextView(this);
        sbTmcFgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvTmcFgG);
        tvTmcFgB = new TextView(this);
        sbTmcFgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvTmcFgB);
        contentBox.addView(panelColor);

        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!syncing) {
                    captureTmc();
                }
                syncLabels();
                updateTmcPreview();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (!syncing) {
                    captureTmc();
                    sendCfg("apply");
                    status("已应用：全程路况设置");
                }
            }
        };
        SeekBar[] all = {sbTmcX, sbTmcY, sbTmcW, sbTmcH,
                sbTmcBgR, sbTmcBgG, sbTmcBgB, sbTmcFgR, sbTmcFgG, sbTmcFgB};
        for (SeekBar sb : all) {
            sb.setOnSeekBarChangeListener(l);
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captureTmc();
                sendCfg("apply");
                status("已应用：全程路况设置");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
                status("已读取当前配置");
            }
        }), rowParams());
        buttons.addView(button("恢复默认", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tmcShow = true;
                tmcX = 48;
                tmcY = 79;
                tmcW = 24;
                tmcH = 452;
                tmcMarkBgR = tmcMarkBgG = tmcMarkBgB = 255;
                tmcMarkFgR = 43;
                tmcMarkFgG = 112;
                tmcMarkFgB = 255;
                refreshSliders();
                sendCfg("apply");
                status("已恢复默认：X=48 Y=79 W=24 H=452");
            }
        }), rowParams());
        contentBox.addView(buttons);
        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

    private void captureTmc() {
        if (sbTmcX == null) {
            return;
        }
        tmcX = sbTmcX.getProgress();
        tmcY = sbTmcY.getProgress();
        tmcW = sbTmcW.getProgress() + 4;
        tmcH = sbTmcH.getProgress() + 40;
        tmcMarkBgR = sbTmcBgR.getProgress();
        tmcMarkBgG = sbTmcBgG.getProgress();
        tmcMarkBgB = sbTmcBgB.getProgress();
        tmcMarkFgR = sbTmcFgR.getProgress();
        tmcMarkFgG = sbTmcFgG.getProgress();
        tmcMarkFgB = sbTmcFgB.getProgress();
        if (cbTmcShow != null) {
            tmcShow = cbTmcShow.isChecked();
        }
    }

    private void updateTmcPreview() {
        if (vTmcBgPreview != null && sbTmcBgR != null) {
            setPreviewColor(vTmcBgPreview, 0xFF000000 | (sbTmcBgR.getProgress() << 16)
                    | (sbTmcBgG.getProgress() << 8) | sbTmcBgB.getProgress());
        }
        if (vTmcFgPreview != null && sbTmcFgR != null) {
            setPreviewColor(vTmcFgPreview, 0xFF000000 | (sbTmcFgR.getProgress() << 16)
                    | (sbTmcFgG.getProgress() << 8) | sbTmcFgB.getProgress());
        }
    }

    private void buildLaneContent() {
        TextView hint = text("副屏车道指引条：巡航与导航统一使用自绘卡样式（圆角底色 + 等宽车道箭头），"
                        + "位置 / 缩放 / 透明度 / 背景色 / 前景色共用一套配置，应用后立即生效。\n"
                        + "（巡航不再复制主屏车道面板；原生副屏车道指引条已关闭，避免重复显示。）",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panelPos = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panelPos, "X 偏移（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panelPos, "Y 偏移（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panelPos, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);

        cbLaneShow = new android.widget.CheckBox(this);
        cbLaneShow.setText("显示车道指引");
        cbLaneShow.setChecked(laneShow);
        cbLaneShow.setTextColor(0xFFE0E6F0);
        panelPos.addView(cbLaneShow);
        contentBox.addView(panelPos);

        LinearLayout panelColor = groupBox("透明度与颜色");
        tvAlpha = new TextView(this);
        sbAlpha = addSliderRow(panelColor, "透明度（%）", 0, ALPHA_MAX, tvAlpha);

        panelColor.addView(text("前景色（箭头 / 分隔线）", 13, 0xFF8A93A0, false));
        vFgPreview = colorPreview(0xFFFFFFFF);
        panelColor.addView(vFgPreview, previewParams());
        tvFgR = new TextView(this);
        sbFgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvFgR);
        tvFgG = new TextView(this);
        sbFgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvFgG);
        tvFgB = new TextView(this);
        sbFgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvFgB);

        cbLaneBg = new android.widget.CheckBox(this);
        cbLaneBg.setText("使用自定义背景色（不勾选=默认蓝底）");
        cbLaneBg.setChecked(laneBgCustom);
        cbLaneBg.setTextColor(0xFFE0E6F0);
        panelColor.addView(cbLaneBg);
        vBgPreview = colorPreview(0xFF1E63D8);
        panelColor.addView(vBgPreview, previewParams());
        tvBgR = new TextView(this);
        sbBgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvBgR);
        tvBgG = new TextView(this);
        sbBgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvBgG);
        tvBgB = new TextView(this);
        sbBgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvBgB);
        contentBox.addView(panelColor);

        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && (seekBar == sbBgR || seekBar == sbBgG || seekBar == sbBgB)
                        && cbLaneBg != null && !cbLaneBg.isChecked()) {
                    /* 拖颜色即视为要自定义背景，自动勾选 */
                    cbLaneBg.setChecked(true);
                }
                syncLabels();
                captureCurrent();
                updateLanePreview();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        SeekBar[] all = {sbX, sbY, sbScale, sbAlpha, sbFgR, sbFgG, sbFgB,
                sbBgR, sbBgG, sbBgB};
        for (SeekBar sb : all) {
            sb.setOnSeekBarChangeListener(l);
        }
        if (cbLaneBg != null) {
            cbLaneBg.setOnCheckedChangeListener(
                    new android.widget.CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(android.widget.CompoundButton buttonView,
                                                     boolean isChecked) {
                            updateLanePreview();
                        }
                    });
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captureCurrent();
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        buttons.addView(button("恢复默认", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                /* v45：一键恢复车道指引全部默认（与 EtaConfig DEF_LANE_* 一致） */
                laneShow = true;
                laneX = 900;
                laneY = 97;
                laneScale = 1f;
                laneAlpha = 255;
                laneBgCustom = false;
                laneBgR = 30;
                laneBgG = 99;
                laneBgB = 216;
                laneFgR = 255;
                laneFgG = 255;
                laneFgB = 255;
                refreshSliders();
                sendLaneCfg();
                status("已恢复车道指引全部默认设置");
            }
        }), rowParams());
        contentBox.addView(buttons);
        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

    private void updateLanePreview() {
        if (vFgPreview != null && sbFgR != null) {
            setPreviewColor(vFgPreview, 0xFF000000 | (sbFgR.getProgress() << 16)
                    | (sbFgG.getProgress() << 8) | sbFgB.getProgress());
        }
        if (vBgPreview == null) {
            return;
        }
        boolean custom = cbLaneBg != null && cbLaneBg.isChecked();
        int c = custom ? (0xFF000000 | (sbBgR.getProgress() << 16)
                | (sbBgG.getProgress() << 8) | sbBgB.getProgress()) : 0xFF1E63D8;
        setPreviewColor(vBgPreview, c);
    }

    private void registerRestartReceiver() {
        if (restartRx != null) {
            return;
        }
        restartRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                status("高德已重启配置，正在重新打开…");
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                        new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    Intent it = new Intent();
                                    it.setClassName("com.autonavi.amapauto",
                                            "com.autonavi.auto.remote.fill.UsbFillActivity");
                                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    startActivity(it);
                                } catch (Throwable ignore) {
                                }
                            }
                        }, 1300L);
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter("com.dsheta.RESTART_AMAP");
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(restartRx, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(restartRx, f);
        }
    }

    /** v46：每个组件的功能说明（红字，显示在组件名下方）。 */
    private String componentIntro(String name) {
        if (CMP_ETA.equals(name)) {
            return "在仪表盘中显示导航的到达信息，预计到达时间，预计剩余里程，只有在导航状态仪表盘才会显示";
        }
        if (CMP_NAV.equals(name)) {
            return "在仪表盘中显示下一道路方向及下下一道路方向预测，只有在导航状态仪表盘才会显示";
        }
        if (CMP_SRV.equals(name)) {
            return "在仪表盘中显示最多两个服务区信息，服务的设施会略晚一点出现，只有在导航状态仪表盘才会显示";
        }
        if (CMP_LIM.equals(name)) {
            return "在仪表盘中显示当前道路的限速与当前道路的名称信息，在巡航和导航状态下均会显示";
        }
        if (CMP_LANE.equals(name)) {
            return "在仪表盘中显示当前道路的车道信息，巡航状态下只有车道信息，导航状态下会高亮推荐车道，只有在有多车道的路段会显示，与中控一致";
        }
        if (CMP_TMC.equals(name)) {
            return "在仪表盘上显示导航全程路况条：按分段路况着色、白色描边，底部车标随行程移动，只有在导航状态且路况数据有效时显示";
        }
        return null;
    }

    private void buildContent() {
        contentBox.removeAllViews();
        tvX = tvY = tvScale = tvAlpha = null;
        sbX = sbY = sbScale = sbAlpha = null;
        sbFgR = sbFgG = sbFgB = sbBgR = sbBgG = sbBgB = null;
        tvFgR = tvFgG = tvFgB = tvBgR = tvBgG = tvBgB = null;
        vFgPreview = vBgPreview = null;
        tvStatus = null;
        cbLaneShow = cbLaneBg = null;
        cbTmcShow = null;
        sbTmcX = sbTmcY = sbTmcW = sbTmcH = null;
        sbTmcBgR = sbTmcBgG = sbTmcBgB = sbTmcFgR = sbTmcFgG = sbTmcFgB = null;
        tvTmcX = tvTmcY = tvTmcW = tvTmcH = null;
        tvTmcBgR = tvTmcBgG = tvTmcBgB = tvTmcFgR = tvTmcFgG = tvTmcFgB = null;
        vTmcBgPreview = vTmcFgPreview = null;
        cbDnLamp = cbDnForce = null;
        cbDbgNoLane = cbDbgNoNavi = cbDbgNoIcon = null;
        btnNightStart = btnNightEnd = null;

        TextView title = text(selected, 24, 0xFFFFFFFF, true);
        contentBox.addView(title);

        /* v46：组件说明（红字，位于组件名下方，字号略小于组件名） */
        String intro = componentIntro(selected);
        if (intro != null) {
            TextView introView = text(intro, 19, 0xFFFF4D4F, false);
            introView.setLineSpacing(dp(2), 1f);
            introView.setPadding(dp(2), dp(4), dp(6), dp(10));
            contentBox.addView(introView);
        }

        if (CMP_LIM.equals(selected)) {
            buildLimContent();
            return;
        }
        if (CMP_SRV.equals(selected)) {
            buildSrvContent();
            return;
        }
        if (CMP_LANE.equals(selected)) {
            buildLaneContent();
            return;
        }
        if (CMP_TMC.equals(selected)) {
            buildTmcContent();
            return;
        }
        if (CMP_OTHER.equals(selected)) {
            buildOtherContent();
            return;
        }
        boolean eta = CMP_ETA.equals(selected);
        boolean nav = CMP_NAV.equals(selected);        if (!eta && !nav) {
            TextView tip = text("该组件暂未开放调参。", 14, 0xFF8A93A0, false);
            tip.setPadding(0, dp(10), 0, 0);
            contentBox.addView(tip);
            return;
        }

        TextView hint = text("位置/缩放，以及透明度、前景色、背景色；超出可用区域（1920×610）会自动贴边。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        // ===== 位置/缩放 =====
        LinearLayout panelPos = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panelPos, "X 偏移（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panelPos, "Y 偏移（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panelPos, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);
        contentBox.addView(panelPos);

        // ===== 透明度与颜色 =====
        LinearLayout panelColor = groupBox("透明度与颜色");
        tvAlpha = new TextView(this);
        sbAlpha = addSliderRow(panelColor, "透明度（%）", 0, ALPHA_MAX, tvAlpha);

        panelColor.addView(text("前景色（文字/图标）", 13, 0xFF8A93A0, false));
        vFgPreview = colorPreview(0xFFFFFFFF);
        panelColor.addView(vFgPreview, previewParams());
        tvFgR = new TextView(this);
        sbFgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvFgR);
        tvFgG = new TextView(this);
        sbFgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvFgG);
        tvFgB = new TextView(this);
        sbFgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvFgB);

        panelColor.addView(text("背景色", 13, 0xFF8A93A0, false));
        vBgPreview = colorPreview(0xFF3E3E3E);
        panelColor.addView(vBgPreview, previewParams());
        tvBgR = new TextView(this);
        sbBgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvBgR);
        tvBgG = new TextView(this);
        sbBgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvBgG);
        tvBgB = new TextView(this);
        sbBgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvBgB);
        contentBox.addView(panelColor);

        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                syncLabels();
                captureCurrent();
                updatePreviews();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        SeekBar[] all = {sbX, sbY, sbScale, sbAlpha, sbFgR, sbFgG, sbFgB,
                sbBgR, sbBgG, sbBgB};
        for (SeekBar sb : all) {
            sb.setOnSeekBarChangeListener(l);
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        buttons.addView(button("恢复默认", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("reset");
            }
        }), rowParams());
        contentBox.addView(buttons);

        android.widget.CheckBox cbShow = new android.widget.CheckBox(this);
        cbShow.setText(CMP_NAV.equals(selected) ? "显示导航卡" : "显示 ETA 卡片");
        cbShow.setTextColor(0xFFE6EAF2);
        cbShow.setChecked(CMP_NAV.equals(selected) ? navShow : etaShow);
        cbShow.setPadding(0, dp(10), 0, 0);
        cbShow.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                if (CMP_NAV.equals(selected)) {
                    navShow = v;
                } else {
                    etaShow = v;
                }
            }
        });
        contentBox.addView(cbShow);

        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);

        refreshSliders();
    }

    private View colorPreview(int color) {
        View v = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), 0xFF3A4250);
        v.setBackground(bg);
        return v;
    }

    private LinearLayout.LayoutParams previewParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(36));
        lp.setMargins(0, dp(4), 0, dp(6));
        return lp;
    }

    private void buildLimContent() {
        TextView hint = text("限速 + 当前道路卡片：红圈限速 + 路名；坐标以卡片中心点为参考（无限制时红圈自动隐藏）。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);
        LinearLayout panel = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "X 中心（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "Y 中心（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);
        contentBox.addView(panel);
        LinearLayout panelColor = groupBox("透明度与颜色");
        tvAlpha = new TextView(this);
        sbAlpha = addSliderRow(panelColor, "透明度（%）", 0, ALPHA_MAX, tvAlpha);
        panelColor.addView(text("前景色（路名文字，红圈保持不变）", 13, 0xFF8A93A0, false));
        vFgPreview = colorPreview(0xFFFFFFFF);
        panelColor.addView(vFgPreview, previewParams());
        tvFgR = new TextView(this);
        sbFgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvFgR);
        tvFgG = new TextView(this);
        sbFgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvFgG);
        tvFgB = new TextView(this);
        sbFgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvFgB);
        panelColor.addView(text("背景色", 13, 0xFF8A93A0, false));
        vBgPreview = colorPreview(0xFF0C0C10);
        panelColor.addView(vBgPreview, previewParams());
        tvBgR = new TextView(this);
        sbBgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvBgR);
        tvBgG = new TextView(this);
        sbBgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvBgG);
        tvBgB = new TextView(this);
        sbBgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvBgB);
        contentBox.addView(panelColor);
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    captureCurrent();
                }
                syncLabels();
                updatePreviews();
            }
            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        if (sbX != null) {
            sbX.setOnSeekBarChangeListener(l);
        }
        if (sbY != null) {
            sbY.setOnSeekBarChangeListener(l);
        }
        if (sbViewLevel != null) {
            sbViewLevel.setOnSeekBarChangeListener(l);
        }
        if (sbViewPitch != null) {
            sbViewPitch.setOnSeekBarChangeListener(l);
        }
        if (sbInstLevel != null) {
            sbInstLevel.setOnSeekBarChangeListener(l);
        }
        if (sbInstPitch != null) {
            sbInstPitch.setOnSeekBarChangeListener(l);
        }
        sbScale.setOnSeekBarChangeListener(l);
        sbAlpha.setOnSeekBarChangeListener(l);
        sbFgR.setOnSeekBarChangeListener(l);
        sbFgG.setOnSeekBarChangeListener(l);
        sbFgB.setOnSeekBarChangeListener(l);
        sbBgR.setOnSeekBarChangeListener(l);
        sbBgG.setOnSeekBarChangeListener(l);
        sbBgB.setOnSeekBarChangeListener(l);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        buttons.addView(button("恢复默认", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("reset");
            }
        }), rowParams());
        contentBox.addView(buttons);
        android.widget.CheckBox cbLim = new android.widget.CheckBox(this);
        cbLim.setText("显示限速卡");
        cbLim.setTextColor(0xFFE6EAF2);
        cbLim.setChecked(limShow);
        cbLim.setPadding(0, dp(10), 0, 0);
        cbLim.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                limShow = v;
            }
        });
        contentBox.addView(cbLim);

        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

    /** 服务区面板：位置与缩放（绿底白字两行，同主屏样式）。 */
    private void buildSrvContent() {
        TextView hint = text("服务区预告卡：绿底两行（服务区名 + 距离）+ 设施图标 + 建设中标记；坐标以卡片中心点为参考。",
                13, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        contentBox.addView(hint);

        LinearLayout panel = groupBox("位置与缩放");
        tvX = new TextView(this);
        sbX = addSliderRow(panel, "X 中心（px）", 0, X_MAX, tvX);
        tvY = new TextView(this);
        sbY = addSliderRow(panel, "Y 中心（px）", 0, Y_MAX, tvY);
        tvScale = new TextView(this);
        sbScale = addSliderRow(panel, "缩放（%）", SCALE_MIN, SCALE_MAX, tvScale);
        contentBox.addView(panel);

        LinearLayout panelColor = groupBox("透明度与颜色");
        tvAlpha = new TextView(this);
        sbAlpha = addSliderRow(panelColor, "透明度（%）", 0, ALPHA_MAX, tvAlpha);
        panelColor.addView(text("前景色（服务区名/距离文字）", 13, 0xFF8A93A0, false));
        vFgPreview = colorPreview(0xFFFFFFFF);
        panelColor.addView(vFgPreview, previewParams());
        tvFgR = new TextView(this);
        sbFgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvFgR);
        tvFgG = new TextView(this);
        sbFgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvFgG);
        tvFgB = new TextView(this);
        sbFgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvFgB);
        panelColor.addView(text("背景色（卡片底色）", 13, 0xFF8A93A0, false));
        vBgPreview = colorPreview(0xFF14684A);
        panelColor.addView(vBgPreview, previewParams());
        tvBgR = new TextView(this);
        sbBgR = addSliderRow(panelColor, "R", 0, RGB_MAX, tvBgR);
        tvBgG = new TextView(this);
        sbBgG = addSliderRow(panelColor, "G", 0, RGB_MAX, tvBgG);
        tvBgB = new TextView(this);
        sbBgB = addSliderRow(panelColor, "B", 0, RGB_MAX, tvBgB);
        contentBox.addView(panelColor);

        android.widget.CheckBox cbShow = new android.widget.CheckBox(this);
        cbShow.setText("显示服务区卡片");
        cbShow.setTextColor(0xFFE6EAF2);
        cbShow.setChecked(srvShow);
        cbShow.setPadding(0, dp(8), 0, 0);
        cbShow.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                srvShow = v;
            }
        });
        contentBox.addView(cbShow);

        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    captureCurrent();
                }
                syncLabels();
                updatePreviews();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        if (sbX != null) {
            sbX.setOnSeekBarChangeListener(l);
        }
        if (sbY != null) {
            sbY.setOnSeekBarChangeListener(l);
        }
        if (sbViewLevel != null) {
            sbViewLevel.setOnSeekBarChangeListener(l);
        }
        if (sbViewPitch != null) {
            sbViewPitch.setOnSeekBarChangeListener(l);
        }
        if (sbInstLevel != null) {
            sbInstLevel.setOnSeekBarChangeListener(l);
        }
        if (sbInstPitch != null) {
            sbInstPitch.setOnSeekBarChangeListener(l);
        }
        sbScale.setOnSeekBarChangeListener(l);
        sbAlpha.setOnSeekBarChangeListener(l);
        sbFgR.setOnSeekBarChangeListener(l);
        sbFgG.setOnSeekBarChangeListener(l);
        sbFgB.setOnSeekBarChangeListener(l);
        sbBgR.setOnSeekBarChangeListener(l);
        sbBgG.setOnSeekBarChangeListener(l);
        sbBgB.setOnSeekBarChangeListener(l);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, dp(14), 0, dp(6));
        buttons.addView(button("应用", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("apply");
            }
        }), rowParams());
        buttons.addView(button("读取当前", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                query();
            }
        }), rowParams());
        buttons.addView(button("恢复默认", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCfg("reset");
            }
        }), rowParams());
        contentBox.addView(buttons);
        tvStatus = text("", 14, 0xFF7DD3A0, false);
        tvStatus.setPadding(0, dp(4), 0, 0);
        contentBox.addView(tvStatus);
        refreshSliders();
    }

    private LinearLayout groupBox(String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1B1F27);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), 0xFF2C333F);
        box.setBackground(bg);
        box.setPadding(dp(18), dp(12), dp(18), dp(14));
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        boxLp.setMargins(0, 0, 0, dp(12));
        box.setLayoutParams(boxLp);
        box.addView(text(title, 17, 0xFF7CC4FF, true));
        return box;
    }

    private SeekBar addSliderRow(LinearLayout root, String label, int min, int max, TextView value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, 0);

        TextView lb = text(label, 16, 0xFFE6E8EB, false);
        lb.setWidth(dp(160));
        row.addView(lb);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        row.addView(sb, new LinearLayout.LayoutParams(0, dp(40), 1f));

        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        value.setTextColor(0xFF4EA1FF);
        value.setGravity(Gravity.END);
        value.setWidth(dp(120));
        row.addView(value);
        root.addView(row);
        return sb;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(6), 0, dp(6), 0);
        return p;
    }

    // ---------- 逻辑 ----------

    private void captureCurrent() {
        if (syncing) {
            return;
        }
        if (CMP_OTHER.equals(selected)) {
            if (cbViewLock != null) {
                viewLock = cbViewLock.isChecked();
            }
            if (sbViewLevel != null) {
                viewLevel = (sbViewLevel.getProgress() + 10) / 2f;   /* 10..40 -> 5.0..20.0 */
            }
            if (sbViewPitch != null) {
                int pv = sbViewPitch.getProgress();
                viewPitch = pv <= 0 ? -1f : pv;
            }
            if (cbInstLock != null) {
                instLock = cbInstLock.isChecked();
            }
            if (sbInstLevel != null) {
            if (cbRedEdge != null) {
                redEdge = cbRedEdge.isChecked();
            }
            if (cbDbgNoLane != null) {
                dbgNoLaneHook = cbDbgNoLane.isChecked();
            }
            if (cbDbgNoNavi != null) {
                dbgNoNaviHook = cbDbgNoNavi.isChecked();
            }
            if (cbDbgNoIcon != null) {
                dbgNoIconHook = cbDbgNoIcon.isChecked();
            }
                instLevel = sbInstLevel.getProgress();
                mapScale = instLevel;
            }
            if (sbInstPitch != null) {
                int ipv = sbInstPitch.getProgress();
                instPitch = ipv <= 0 ? -1f : ipv;
            }
            if (cbDnLamp != null) {
                dnLamp = cbDnLamp.isChecked();
            }
            if (cbDnForce != null) {
                dnForce = cbDnForce.isChecked();
            }
            return;
        }
        if (CMP_TMC.equals(selected)) {
            captureTmc();
            return;
        }
        if (sbX == null) {
            return;
        }
        int x = sbX.getProgress();
        int y = sbY.getProgress();
        if (CMP_LANE.equals(selected)) {
            laneX = sbX.getProgress();
            laneY = sbY.getProgress();
            if (sbScale != null) {
                laneScale = (sbScale.getProgress() + SCALE_MIN) / 100f;
            }
            if (sbAlpha != null) {
                laneAlpha = Math.round(sbAlpha.getProgress() * 255f / ALPHA_MAX);
            }
            if (cbLaneShow != null) {
                laneShow = cbLaneShow.isChecked();
            }
            if (cbLaneBg != null) {
                laneBgCustom = cbLaneBg.isChecked();
            }
            if (sbBgR != null) {
                laneBgR = sbBgR.getProgress();
                laneBgG = sbBgG.getProgress();
                laneBgB = sbBgB.getProgress();
            }
            if (sbFgR != null) {
                laneFgR = sbFgR.getProgress();
                laneFgG = sbFgG.getProgress();
                laneFgB = sbFgB.getProgress();
            }
            return;
        }
        if (sbScale == null) {
            return;
        }
        float sc = (sbScale.getProgress() + SCALE_MIN) / 100f;
        int a = Math.round(sbAlpha.getProgress() * 255f / ALPHA_MAX);
        int fg = 0xFF000000 | (sbFgR.getProgress() << 16)
                | (sbFgG.getProgress() << 8) | sbFgB.getProgress();
        int bg = 0xFF000000 | (sbBgR.getProgress() << 16)
                | (sbBgG.getProgress() << 8) | sbBgB.getProgress();
        if (CMP_NAV.equals(selected)) {
            navX = x;
            navY = y;
            navScale = sc;
            navAlpha = a;
            navFg = fg;
            navBg = bg;
        } else if (CMP_LIM.equals(selected)) {
            limX = x;
            limY = y;
            limScale = sc;
            limAlpha = a;
            limFg = fg;
            limBg = bg;
        } else if (CMP_SRV.equals(selected)) {
            srvX = x;
            srvY = y;
            srvScale = sc;
            srvAlpha = a;
            srvFg = fg;
            srvBg = bg;
        } else {
            etaX = x;
            etaY = y;
            etaScale = sc;
            etaAlpha = a;
            etaFg = fg;
            etaBg = bg;
        }
    }

    private void refreshSliders() {
        if (CMP_TMC.equals(selected)) {
            syncing = true;
            try {
                sbTmcX.setProgress(clamp(tmcX, 0, X_MAX));
                sbTmcY.setProgress(clamp(tmcY, 0, Y_MAX));
                sbTmcW.setProgress(clamp(tmcW - 4, 0, 196));
                sbTmcH.setProgress(clamp(tmcH - 40, 0, 570));
                sbTmcBgR.setProgress(clamp(tmcMarkBgR, 0, 255));
                sbTmcBgG.setProgress(clamp(tmcMarkBgG, 0, 255));
                sbTmcBgB.setProgress(clamp(tmcMarkBgB, 0, 255));
                sbTmcFgR.setProgress(clamp(tmcMarkFgR, 0, 255));
                sbTmcFgG.setProgress(clamp(tmcMarkFgG, 0, 255));
                sbTmcFgB.setProgress(clamp(tmcMarkFgB, 0, 255));
                if (cbTmcShow != null) {
                    cbTmcShow.setChecked(tmcShow);
                }
            } finally {
                syncing = false;
            }
            syncLabels();
            updateTmcPreview();
            return;
        }
        if (CMP_OTHER.equals(selected)) {
            if (cbDnLamp != null) {
                cbDnLamp.setChecked(dnLamp);
            }
            if (cbDnForce != null) {
                cbDnForce.setChecked(dnForce);
            }
            if (cbViewLock != null) {
                cbViewLock.setChecked(viewLock);
            }
            if (sbViewLevel != null) {
                sbViewLevel.setProgress(clamp(Math.round(viewLevel * 2f) - 10, 0, 30));
            }
            if (sbViewPitch != null) {
                sbViewPitch.setProgress(viewPitch <= 0 ? 0 : clamp(Math.round(viewPitch), 0, 89));
            }
            if (cbInstLock != null) {
                cbInstLock.setChecked(instLock);
            }
            if (sbInstLevel != null) {
                sbInstLevel.setProgress(clamp(instLevel, 0, 20));
            }
            if (sbInstPitch != null) {
                sbInstPitch.setProgress(instPitch <= 0 ? 0 : clamp(Math.round(instPitch), 0, 89));
            }
            updateDnButtons();
            syncLabels();
            return;
        }
        if (sbX == null) {
            return;
        }
        int x;
        int y;
        float sc;
        int a = 255;
        int fg = 0xFFFFFFFF;
        int bg = 0xFF000000;
        if (CMP_LIM.equals(selected)) {
            x = limX;
            y = limY;
            sc = limScale;
            a = limAlpha;
            fg = limFg;
            bg = limBg;
        } else if (CMP_SRV.equals(selected)) {
            x = srvX;
            y = srvY;
            sc = srvScale;
            a = srvAlpha;
            fg = srvFg;
            bg = srvBg;
        } else if (CMP_NAV.equals(selected)) {
            x = navX;
            y = navY;
            sc = navScale;
            a = navAlpha;
            fg = navFg;
            bg = navBg;
        } else {
            x = etaX;
            y = etaY;
            sc = etaScale;
            a = etaAlpha;
            fg = etaFg;
            bg = etaBg;
        }
        if (CMP_LANE.equals(selected)) {
            syncing = true;
            try {
                sbX.setProgress(clamp(laneX, 0, X_MAX));
                sbY.setProgress(clamp(laneY, 0, Y_MAX));
                if (sbScale != null) {
                    sbScale.setProgress(clamp((int) Math.round(laneScale * 100f) - SCALE_MIN,
                            0, SCALE_MAX - SCALE_MIN));
                }
                if (sbAlpha != null) {
                    sbAlpha.setProgress(clamp(Math.round(laneAlpha * ALPHA_MAX / 255f), 0, ALPHA_MAX));
                }
                if (sbBgR != null) {
                    int r = laneBgCustom ? laneBgR : 30;
                    int g = laneBgCustom ? laneBgG : 99;
                    int b = laneBgCustom ? laneBgB : 216;
                    sbBgR.setProgress(clamp(r, 0, RGB_MAX));
                    sbBgG.setProgress(clamp(g, 0, RGB_MAX));
                    sbBgB.setProgress(clamp(b, 0, RGB_MAX));
                }
                if (sbFgR != null) {
                    sbFgR.setProgress(clamp(laneFgR, 0, RGB_MAX));
                    sbFgG.setProgress(clamp(laneFgG, 0, RGB_MAX));
                    sbFgB.setProgress(clamp(laneFgB, 0, RGB_MAX));
                }
                if (cbLaneShow != null) {
                    cbLaneShow.setChecked(laneShow);
                }
                if (cbLaneBg != null) {
                    cbLaneBg.setChecked(laneBgCustom);
                }
            } finally {
                syncing = false;
            }
            syncLabels();
            updateLanePreview();
            return;
        }
        sbX.setProgress(clamp(x, 0, X_MAX));
        sbY.setProgress(clamp(y, 0, Y_MAX));
        if (sbScale != null) {
            sbScale.setProgress(clamp((int) Math.round(sc * 100f) - SCALE_MIN,
                    0, SCALE_MAX - SCALE_MIN));
        }
        if (sbAlpha != null) {
            sbAlpha.setProgress(clamp(Math.round(a * ALPHA_MAX / 255f), 0, ALPHA_MAX));
            int fr = (fg >> 16) & 0xFF;
            int fgg = (fg >> 8) & 0xFF;
            int fb = fg & 0xFF;
            int br = (bg >> 16) & 0xFF;
            int bgg = (bg >> 8) & 0xFF;
            int bb = bg & 0xFF;
            sbFgR.setProgress(fr);
            sbFgG.setProgress(fgg);
            sbFgB.setProgress(fb);
            sbBgR.setProgress(br);
            sbBgG.setProgress(bgg);
            sbBgB.setProgress(bb);
        }
        syncLabels();
        updatePreviews();
    }

    private void syncLabels() {
        if (CMP_TMC.equals(selected)) {
            if (tvTmcX != null) {
                tvTmcX.setText(String.valueOf(sbTmcX.getProgress()));
                tvTmcY.setText(String.valueOf(sbTmcY.getProgress()));
                tvTmcW.setText(String.valueOf(sbTmcW.getProgress() + 4));
                tvTmcH.setText(String.valueOf(sbTmcH.getProgress() + 40));
            }
            if (tvTmcBgR != null && sbTmcBgR != null) {
                tvTmcBgR.setText(String.valueOf(sbTmcBgR.getProgress()));
                tvTmcBgG.setText(String.valueOf(sbTmcBgG.getProgress()));
                tvTmcBgB.setText(String.valueOf(sbTmcBgB.getProgress()));
                tvTmcFgR.setText(String.valueOf(sbTmcFgR.getProgress()));
                tvTmcFgG.setText(String.valueOf(sbTmcFgG.getProgress()));
                tvTmcFgB.setText(String.valueOf(sbTmcFgB.getProgress()));
            }
            return;
        }
        if (CMP_OTHER.equals(selected)) {
            if (tvViewLevel != null && sbViewLevel != null) {
                tvViewLevel.setText(String.format(java.util.Locale.US, "%.1f",
                        (sbViewLevel.getProgress() + 10) / 2f));
            }
            if (tvViewPitch != null && sbViewPitch != null) {
                tvViewPitch.setText(sbViewPitch.getProgress() <= 0 ? "不强制"
                        : String.valueOf(sbViewPitch.getProgress()));
            }
            if (tvInstLevel != null && sbInstLevel != null) {
                tvInstLevel.setText(String.valueOf(sbInstLevel.getProgress()));
            }
            if (tvInstPitch != null && sbInstPitch != null) {
                tvInstPitch.setText(sbInstPitch.getProgress() <= 0 ? "不强制"
                        : String.valueOf(sbInstPitch.getProgress()));
            }
            return;
        }
        if (tvX == null) {
            return;
        }
        tvX.setText(String.valueOf(sbX.getProgress()));
        tvY.setText(String.valueOf(sbY.getProgress()));
        if (CMP_LANE.equals(selected)) {
            if (tvScale != null) {
                tvScale.setText(String.valueOf(sbScale.getProgress() + SCALE_MIN));
            }
            if (tvAlpha != null) {
                tvAlpha.setText(String.valueOf(sbAlpha.getProgress()));
            }
            if (tvBgR != null) {
                tvBgR.setText(String.valueOf(sbBgR.getProgress()));
                tvBgG.setText(String.valueOf(sbBgG.getProgress()));
                tvBgB.setText(String.valueOf(sbBgB.getProgress()));
            }
            return;
        }
        if (tvScale != null) {
            tvScale.setText(String.valueOf(sbScale.getProgress() + SCALE_MIN));
        }
        if (tvAlpha == null) {
            return;
        }
        tvAlpha.setText(String.valueOf(sbAlpha.getProgress()));
        tvFgR.setText(String.valueOf(sbFgR.getProgress()));
        tvFgG.setText(String.valueOf(sbFgG.getProgress()));
        tvFgB.setText(String.valueOf(sbFgB.getProgress()));
        tvBgR.setText(String.valueOf(sbBgR.getProgress()));
        tvBgG.setText(String.valueOf(sbBgG.getProgress()));
        tvBgB.setText(String.valueOf(sbBgB.getProgress()));
    }

    private void updatePreviews() {
        if (vFgPreview == null) {
            return;
        }
        int fg = 0xFF000000 | (sbFgR.getProgress() << 16)
                | (sbFgG.getProgress() << 8) | sbFgB.getProgress();
        int bg = 0xFF000000 | (sbBgR.getProgress() << 16)
                | (sbBgG.getProgress() << 8) | sbBgB.getProgress();
        setPreviewColor(vFgPreview, fg);
        setPreviewColor(vBgPreview, bg);
    }

    private void setPreviewColor(View v, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), 0xFF3A4250);
        v.setBackground(bg);
    }

    private void status(String s) {
        if (tvStatus != null) {
            tvStatus.setText(s);
        }
    }

    /** v45：只下发车道指引相关字段（其它组件不受影响）。 */
    private void sendLaneCfg() {
        try {
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "apply");
            i.putExtra("laneShow", laneShow);
            i.putExtra("laneX", laneX);
            i.putExtra("laneY", laneY);
            i.putExtra("laneScale", laneScale);
            i.putExtra("laneAlpha", laneAlpha);
            i.putExtra("laneBg", laneBgCustom
                    ? (0xFF000000 | (laneBgR << 16) | (laneBgG << 8) | laneBgB) : 0);
            i.putExtra("laneFg", 0xFF000000 | (laneFgR << 16) | (laneFgG << 8) | laneFgB);
            sendBroadcast(i);
            status("已发送：车道指引默认设置");
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    private void sendCfg(String cmd) {
        try {
            captureCurrent();
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", cmd);
            if (!"reset".equals(cmd)) {
                i.putExtra("etaX", etaX);
                i.putExtra("etaY", etaY);
                i.putExtra("etaScale", etaScale);
                i.putExtra("etaAlpha", etaAlpha);
                i.putExtra("etaFg", etaFg);
                i.putExtra("etaBg", etaBg);
                i.putExtra("navX", navX);
                i.putExtra("navY", navY);
                i.putExtra("navScale", navScale);
                i.putExtra("navAlpha", navAlpha);
                i.putExtra("navFg", navFg);
                i.putExtra("navBg", navBg);
                i.putExtra("limX", limX);
                i.putExtra("limY", limY);
                i.putExtra("limScale", limScale);
                i.putExtra("limAlpha", limAlpha);
                i.putExtra("limFg", limFg);
                i.putExtra("limBg", limBg);
                i.putExtra("srvX", srvX);
                i.putExtra("srvY", srvY);
                i.putExtra("srvScale", srvScale);
        i.putExtra("srvAlpha", srvAlpha);
        i.putExtra("srvFg", srvFg);
        i.putExtra("srvBg", srvBg);
        i.putExtra("srvShow", srvShow);
        i.putExtra("etaShow", etaShow);
        i.putExtra("navShow", navShow);
        i.putExtra("limShow", limShow);
        i.putExtra("dpiMain", dpiMain);
        i.putExtra("dpiInst", dpiInst);
        i.putExtra("mapScale", mapScale);
        i.putExtra("mapScaleMain", mapScaleMain);
        i.putExtra("inst", mapScale);
        i.putExtra("main", mapScaleMain);
        i.putExtra("laneShow", laneShow);
        i.putExtra("laneX", laneX);
        i.putExtra("laneY", laneY);
        i.putExtra("laneScale", laneScale);
        i.putExtra("laneAlpha", laneAlpha);
        i.putExtra("laneBg", laneBgCustom
                ? (0xFF000000 | (laneBgR << 16) | (laneBgG << 8) | laneBgB) : 0);
        i.putExtra("laneFg", 0xFF000000 | (laneFgR << 16) | (laneFgG << 8) | laneFgB);
        i.putExtra("tmcShow", tmcShow);
        i.putExtra("tmcX", tmcX);
        i.putExtra("tmcY", tmcY);
        i.putExtra("tmcW", tmcW);
        i.putExtra("tmcH", tmcH);
        i.putExtra("tmcMarkBg", 0xFF000000 | (tmcMarkBgR << 16) | (tmcMarkBgG << 8) | tmcMarkBgB);
        i.putExtra("tmcMarkFg", 0xFF000000 | (tmcMarkFgR << 16) | (tmcMarkFgG << 8) | tmcMarkFgB);
        i.putExtra("restartAmap", restartRequested);
        restartRequested = false;
            }
            sendBroadcast(i);
            status("已发送：" + cmd);
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    private void sendViewLock() {
        try {
            captureCurrent();
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "viewlock");
            i.putExtra("lock", viewLock ? 1 : 0);
            i.putExtra("level", viewLock ? viewLevel : -1f);
            i.putExtra("pitch", viewLock ? viewPitch : -1f);
            sendBroadcast(i);
            status("已发送：主屏视野锁定 " + (viewLock ? "开" : "关")
                    + "，比例尺 " + viewLevel
                    + "，俯仰 " + (viewPitch < 0 ? "不强制" : String.valueOf(viewPitch)));
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    private void sendInstLock() {
        try {
            captureCurrent();
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "instlock");
            i.putExtra("lock", instLock ? 1 : 0);
            i.putExtra("level", instLevel);
            i.putExtra("pitch", instLock ? instPitch : -1f);
            sendBroadcast(i);
            status("已发送：副屏视野锁定 " + (instLock ? "开" : "关")
                    + "，级别 " + instLevel
                    + "，俯仰 " + (instPitch < 0 ? "不强制" : String.valueOf(instPitch)));
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    /** v47：刷新一键隐藏按钮文案与颜色。 */
    private void refreshOverlayToggle() {
        if (btnOverlayToggle == null) {
            return;
        }
        try {
            btnOverlayToggle.setText(overlayOff
                    ? "恢复绘制（显示全部组件）"
                    : "一键隐藏组件（不绘制）");
            btnOverlayToggle.setTextColor(0xFF000000);   /* v49：按钮文字黑色 */
        } catch (Throwable ignore) {
        }
    }

    /** v47：下发一键隐藏（不绘制）设置。 */
    private void sendHideAll() {
        try {
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "hideall");
            i.putExtra("on", overlayOff ? 1 : 0);
            sendBroadcast(i);
            status(overlayOff ? "已隐藏全部组件（不绘制）" : "已恢复绘制");
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    /** v44 诊断：下发"跳过哪些 native 钩子"（改后重启高德生效）。 */
    private void sendDbgFlags() {
        try {
            captureCurrent();
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "dbgflag");
            i.putExtra("nolane", dbgNoLaneHook ? 1 : 0);
            i.putExtra("nonavi", dbgNoNaviHook ? 1 : 0);
            i.putExtra("noicon", dbgNoIconHook ? 1 : 0);
            sendBroadcast(i);
            status("已发送诊断设置（重启高德生效）：跳过车道=" + (dbgNoLaneHook ? "是" : "否")
                    + "，跳过导航信号=" + (dbgNoNaviHook ? "是" : "否")
                    + "，跳过图标映射=" + (dbgNoIconHook ? "是" : "否"));
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    private void sendRedEdgeCfg() {
        try {
            captureCurrent();
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "rededgecfg");
            i.putExtra("on", redEdge ? 1 : 0);
            sendBroadcast(i);
            status("已发送：副屏超速红边呼吸光 " + (redEdge ? "开" : "关"));
        } catch (Throwable t) {
            status("发送失败：" + t);
        }
    }

    private void query() {
        try {
            Intent i = new Intent(CTRL_ACTION);
            i.setPackage(AMAP_PKG);
            i.putExtra("CMD", "query");
            sendBroadcast(i);
        } catch (Throwable ignore) {
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
