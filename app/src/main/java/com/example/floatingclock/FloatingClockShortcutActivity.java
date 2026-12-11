package com.example.floatingclock;

import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
import android.util.Log;

/** Handles the desktop shortcut while the launcher remains visible underneath. */
public class FloatingClockShortcutActivity extends Activity {

    private static final String TAG = "FloatingClockShortcut";

    private boolean handled;

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || handled || isFinishing()) {
            return;
        }
        handled = true;

        if (Settings.canDrawOverlays(this)) {
            Intent service = new Intent(this, FloatingClockService.class);
            service.setAction(FloatingClockService.ACTION_START);
            try {
                startForegroundService(service);
                finish();
                return;
            } catch (IllegalStateException | SecurityException exception) {
                Log.w(TAG, "Could not start the floating clock from the widget", exception);
            }
        }

        startActivity(new Intent(this, ClockActivity.class));
        finish();
    }
}
