package com.mockdrive;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 外部控制入口（adb / 一键脚本用）：
 *
 * 开始：
 *   adb shell am broadcast -a com.mockdrive.START --es mode follow --ef speed 40 -p com.mockdrive
 *   adb shell am broadcast -a com.mockdrive.START --es mode fixed --ef lat 29.84 --ef lon 121.47 -p com.mockdrive
 *   adb shell am broadcast -a com.mockdrive.START --es mode file --ef speed 60 -p com.mockdrive
 *
 * 改速度（行驶中，服务里动态注册的接收器处理，不弹界面）：
 *   adb shell am broadcast -a com.mockdrive.CONFIG --ef speed 80 -p com.mockdrive
 *
 * 停止：
 *   adb shell am broadcast -a com.mockdrive.STOP -p com.mockdrive
 */
public class StartReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            if (intent == null) {
                return;
            }
            String action = intent.getAction();
            if (action == null) {
                return;
            }
            if ("com.mockdrive.STOP".equals(action) || "com.mockdrive.CONFIG".equals(action)) {
                // 这两类由服务里动态注册的接收器处理（服务没在跑就忽略）；
                // 这里再补一手：服务在跑时广播会两处都收到，重复设置速度无副作用。
                Log.i("MockDrive", "control broadcast: " + action);
                return;
            }
            // START：Android 12+ 后台不允许直接 startService，
            // 所以先拉起 Activity（前台），由 Activity 启动服务。
            Intent ui = new Intent(context, MainActivity.class);
            ui.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ui.putExtra("autostart", true);
            ui.putExtra("mode", intent.getStringExtra("mode") == null ? "fixed" : intent.getStringExtra("mode"));
            ui.putExtra("speed", Nums.d(intent, "speed", 60));
            ui.putExtra("heading", Nums.d(intent, "heading", 0));
            ui.putExtra("lat", Nums.d(intent, "lat", 0));
            ui.putExtra("lon", Nums.d(intent, "lon", 0));
            ui.putExtra("lat1", Nums.d(intent, "lat1", 0));
            ui.putExtra("lon1", Nums.d(intent, "lon1", 0));
            ui.putExtra("lat2", Nums.d(intent, "lat2", 0));
            ui.putExtra("lon2", Nums.d(intent, "lon2", 0));
            ui.putExtra("durationSec", Nums.l(intent, "durationSec", 600));
            context.startActivity(ui);
            Log.i("MockDrive", "start via broadcast: " + action);
        } catch (Throwable t) {
            Log.e("MockDrive", "start via broadcast failed", t);
        }
    }
}
