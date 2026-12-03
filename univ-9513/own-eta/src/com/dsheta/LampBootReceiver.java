package com.dsheta;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 开机自启大灯联动服务（运行在 com.wt.n2048 进程，与 LampBridgeService 一致）。
 */
public class LampBootReceiver extends BroadcastReceiver {
    private static final String TAG = "DshLamp";

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            Log.i(TAG, "boot receiver: " + (intent == null ? "null" : intent.getAction()));
            Intent i = new Intent(context, LampBridgeService.class);
            i.setAction("com.dsheta.LAMP_BOOT");
            context.startService(i);
        } catch (Throwable t) {
            Log.w(TAG, "boot start service failed", t);
        }
    }
}
