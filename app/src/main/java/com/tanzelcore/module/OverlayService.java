package com.tanzelcore.module;

import android.annotation.SuppressLint;
import android.app.Application;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Collapsible overlay menu for Tanzelcore.
 *
 * Runs as a plain Android WindowManager overlay (TYPE_APPLICATION_OVERLAY),
 * not a hooked render pass - this requires the overlay permission to be
 * granted to the host process at the OS level. Under Xposed/Vector, the
 * window is created in the HOST app's process (Melon Sandbox), so it is the
 * HOST's overlay permission that applies, not a separate app. On most rooted
 * setups this is pre-granted or grantable via `appops set <pkg> SYSTEM_ALERT_WINDOW allow`;
 * this is not verified against your specific device/ROM.
 *
 * Gothic/tanzelcore visual theme: near-black translucent panel, blood-red
 * accent border, serif display font for headers, monospace for values.
 */
public final class OverlayService {

    private static final String TAG = "Tanzelcore";

    private static final int COLOR_BG       = 0xE6120A0E; // near-black, ~90% opacity
    private static final int COLOR_ACCENT   = 0xFF8B1023; // blood red
    private static final int COLOR_ACCENT_2 = 0xFF4A0E16; // darker red, borders
    private static final int COLOR_TEXT     = 0xFFEDE3E6; // bone white
    private static final int COLOR_TEXT_DIM = 0xFFA08890;

    private static boolean started = false;

    private OverlayService() {}

    public static void start(Application app) {
        if (started) return;
        started = true;

        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            private boolean inflated = false;

            @Override public void onActivityResumed(android.app.Activity activity) {
                if (inflated) return;
                inflated = true;
                try {
                    inflate(activity);
                } catch (Throwable t) {
                    Log.e(TAG, "overlay inflate failed", t);
                }
            }
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) {}
            @Override public void onActivityStarted(android.app.Activity a) {}
            @Override public void onActivityPaused(android.app.Activity a) {}
            @Override public void onActivityStopped(android.app.Activity a) {}
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) {}
            @Override public void onActivityDestroyed(android.app.Activity a) {}
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private static void inflate(android.app.Activity activity) {
        WindowManager wm = (WindowManager) activity.getSystemService(android.content.Context.WINDOW_SERVICE);

        int overlayType = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams toggleParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                android.graphics.PixelFormat.TRANSLUCENT);
        toggleParams.gravity = Gravity.TOP | Gravity.START;
        toggleParams.x = 40;
        toggleParams.y = 200;

        // --- collapsed state: just the teddy-bear icon, draggable ---
        ImageView toggle = new ImageView(activity);
        toggle.setImageResource(R.drawable.ic_toggle);
        int iconPx = dp(activity, 44);
        toggle.setLayoutParams(new FrameLayout.LayoutParams(iconPx, iconPx));
        toggle.setPadding(dp(activity, 6), dp(activity, 6), dp(activity, 6), dp(activity, 6));
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(COLOR_BG);
        iconBg.setStroke(dp(activity, 2), COLOR_ACCENT);
        iconBg.setCornerRadius(dp(activity, 10));
        toggle.setBackground(iconBg);

        // --- expanded panel, built lazily and shown/hidden on tap ---
        LinearLayout panel = buildPanel(activity);
        WindowManager.LayoutParams panelParams = new WindowManager.LayoutParams(
                dp(activity, 220),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                android.graphics.PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;

        final boolean[] expanded = { false };
        final float[] lastTouch = { 0f, 0f };
        final int[] startPos = { 0, 0 };
        final boolean[] dragged = { false };

        toggle.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouch[0] = event.getRawX();
                    lastTouch[1] = event.getRawY();
                    startPos[0] = toggleParams.x;
                    startPos[1] = toggleParams.y;
                    dragged[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - lastTouch[0];
                    float dy = event.getRawY() - lastTouch[1];
                    if (Math.abs(dx) > 8 || Math.abs(dy) > 8) dragged[0] = true;
                    toggleParams.x = startPos[0] + (int) dx;
                    toggleParams.y = startPos[1] + (int) dy;
                    wm.updateViewLayout(toggle, toggleParams);
                    panelParams.x = toggleParams.x;
                    panelParams.y = toggleParams.y + iconPx + dp(activity, 6);
                    if (expanded[0]) wm.updateViewLayout(panel, panelParams);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!dragged[0]) {
                        expanded[0] = !expanded[0];
                        panelParams.x = toggleParams.x;
                        panelParams.y = toggleParams.y + iconPx + dp(activity, 6);
                        if (expanded[0]) {
                            try { wm.addView(panel, panelParams); } catch (IllegalStateException ignored) {}
                        } else {
                            try { wm.removeView(panel); } catch (IllegalArgumentException ignored) {}
                        }
                    }
                    return true;
            }
            return false;
        });

        try {
            wm.addView(toggle, toggleParams);
            Log.i(TAG, "overlay toggle attached");
        } catch (Throwable t) {
            Log.e(TAG, "failed to add overlay toggle view - overlay permission likely missing", t);
        }
    }

    private static LinearLayout buildPanel(android.app.Activity activity) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_BG);
        bg.setStroke(dp(activity, 2), COLOR_ACCENT_2);
        bg.setCornerRadius(dp(activity, 14));
        panel.setBackground(bg);

        TextView title = new TextView(activity);
        title.setText("TANZELCORE");
        title.setTextColor(COLOR_ACCENT);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setLetterSpacing(0.12f);
        panel.addView(title);

        View divider = new View(activity);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 1));
        divParams.topMargin = dp(activity, 6);
        divParams.bottomMargin = dp(activity, 10);
        divider.setLayoutParams(divParams);
        divider.setBackgroundColor(COLOR_ACCENT_2);
        panel.addView(divider);

        boolean active = capacityBypassEnabledState();
        boolean failed = capacityBypassFailedState();
        panel.addView(makeToggleRow(activity, "Spawn limit bypass", active));

        TextView status = new TextView(activity);
        status.setText(active ? "hook: active" : (failed ? "hook: FAILED (build mismatch)" : "hook: pending..."));
        status.setTextColor(COLOR_TEXT_DIM);
        status.setTypeface(Typeface.MONOSPACE);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(activity, 4);
        status.setLayoutParams(statusParams);
        panel.addView(status);

        return panel;
    }

    private static LinearLayout makeToggleRow(android.app.Activity activity, String label, boolean initialOn) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextColor(COLOR_TEXT);
        text.setTypeface(Typeface.SANS_SERIF);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        text.setLayoutParams(textParams);
        row.addView(text);

        // Native-backed toggle is already applied once the ctor hook fires -
        // this switch is informational / not wired to re-toggle at runtime in
        // this build (the patch applies per-instance at construction, see
        // status report: no "disable" path implemented, only "always on").
        TextView state = new TextView(activity);
        state.setText(initialOn ? "ON" : "—");
        state.setTextColor(initialOn ? COLOR_ACCENT : COLOR_TEXT_DIM);
        state.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        row.addView(state);

        return row;
    }

    private static boolean capacityBypassEnabledState() {
        try {
            return NativeBridge.isHookActive();
        } catch (Throwable t) {
            return false; // native lib not loaded / symbol missing - honest false, not a guess
        }
    }

    private static boolean capacityBypassFailedState() {
        try {
            return NativeBridge.isHookFailed();
        } catch (Throwable t) {
            return false;
        }
    }

    private static int dp(android.content.Context ctx, int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics());
    }
}
