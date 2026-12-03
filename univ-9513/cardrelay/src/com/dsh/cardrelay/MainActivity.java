package com.dsh.cardrelay;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

/**
 * Requests the screen-capture consent once and then hands the projection token to
 * RelayService, which mirrors the navigation card onto the secondary (cluster) display.
 */
public class MainActivity extends Activity {
    private static final String TAG = "CardRelay";
    private static final int REQ_CAPTURE = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            MediaProjectionManager mpm =
                    (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
        } catch (Throwable t) {
            Log.e(TAG, "request projection failed", t);
            Toast.makeText(this, "无法请求录屏权限: " + t, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_CAPTURE) {
            super.onActivityResult(requestCode, resultCode, data);
            return;
        }
        if (resultCode == RESULT_OK && data != null) {
            Intent svc = new Intent(this, RelayService.class);
            svc.setAction(RelayService.ACTION_START);
            svc.putExtra(RelayService.EXTRA_RESULT_CODE, resultCode);
            svc.putExtra(RelayService.EXTRA_RESULT_DATA, data);
            startForegroundService(svc);
            Log.i(TAG, "projection granted, service started");
        } else {
            Log.w(TAG, "projection denied: " + resultCode);
            Toast.makeText(this, "未授予录屏权限，卡片镜像不启动", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
