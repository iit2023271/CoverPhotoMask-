package com.crazyboss.coverphotomask;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

/** Armed control service — stays alive while the app is enabled, even when
 *  the cover is OFF (OverlayService stops when the cover hides, so it
 *  cannot own the ON triggers).
 *
 *  Owns two ways to turn the cover ON again:
 *   1. Swipe trigger (v2.7: FULLY CUSTOMISABLE in the app): a touchable
 *      zone whose size, position and swipe direction the user sets in
 *      MainActivity ("Swipe trigger — customise") — size 10–400dp,
 *      position preset (corners / edges / bottom centre) plus X/Y offset,
 *      direction up/down/left/right, minimum swipe distance. By default
 *      it is a zone in each BOTTOM CORNER, like the Google Assistant
 *      swipe-up gesture — INVISIBLE, by design. There is no handle,
 *      chevron, background or border on screen: just swipe from a corner
 *      (>40dp, within 3s) and the cover toggles on/off. A plain tap does
 *      nothing. Each corner zone is a generous full-corner area (200dp
 *      wide x 160dp tall), and — v2.6 fix — its BOTTOM edge sits ~30dp
 *      ABOVE the very bottom of the screen, so a swipe starts INSIDE
 *      the zone instead of at the system-reserved bottom edge: in v2.5
 *      the zones sat flush at the very bottom and Android's Home
 *      gesture swallowed the swipe before the overlay ever saw it
 *      (shake worked, swipe did not — the service was running, the
 *      zones simply never received the touch). Start the swipe a little
 *      above the very bottom edge, inside the corner. The zones are
 *      invisible but still touchable: they are plain
 *      TYPE_APPLICATION_OVERLAY windows with a fully transparent
 *      background (alpha 0), made possible by the "draw over other apps"
 *      permission. Nothing to see — the test is the swipe itself, plus
 *      the short vibration + toast on touch-down, and the
 *      "Last swipe-zone touch" line in the app's status. A
 *      "Show zone outline" switch in the app makes the zone visible
 *      (translucent red) while he adjusts it.
 *   2. Shake x3 = cover ON (accelerometer, 3 hard shakes within ~2.5s).
 *      A 3s cooldown after a shake-OFF stops the same shakes turning the
 *      cover straight back on.
 *
 *  Master enable/disable: when the app is disabled this service stops,
 *  the corner zones and shake listener go away, and the cover is removed. */
public class ControlService extends Service {
    public static final String ACTION_ARM = "com.crazyboss.coverphotomask.ARM";
    public static final String ACTION_STOP = "com.crazyboss.coverphotomask.STOP";
    public static final String ACTION_DISABLE = "com.crazyboss.coverphotomask.DISABLE";
    public static final String ACTION_TOGGLE_COVER = "com.crazyboss.coverphotomask.TOGGLE_COVER";

    private static final String CHANNEL = "cover_control";
    private static final int NOTIF_ID = 78;
    // Swipe-zone defaults (v2.7: every one of these is customisable in
    // the app and read from prefs in rearm() — the constants below are
    // only the defaults). Bottom presets sit CORNER_BOTTOM_INSET_DP
    // above the very bottom of the screen — the system Home gesture owns
    // the very bottom edge, so a zone flush with it never receives the
    // swipe (v2.5 bug: shake worked, swipe did not).
    // INVISIBLE by default: no handle, chevron or background (see
    // makeCornerZone), unless "Show zone outline" is ON.
    static final int DEF_ZONE_W_DP = 200;
    static final int DEF_ZONE_H_DP = 160;
    private static final int CORNER_BOTTOM_INSET_DP = 30;
    static final int DEF_SWIPE_MIN_DP = 40;
    static final int DEF_SWIPE_MAX_SEC = 3;
    private static final int SWIPE_MAX_DRIFT_DP = 180;
    // Direction values (must match MainActivity's direction spinner order).
    static final int DIR_UP = 0;
    static final int DIR_DOWN = 1;
    static final int DIR_LEFT = 2;
    static final int DIR_RIGHT = 3;
    // Position values (must match MainActivity's position spinner order).
    static final int POS_BOTTOM_LEFT = 0;
    static final int POS_BOTTOM_RIGHT = 1;
    static final int POS_BOTH_BOTTOM = 2;
    static final int POS_TOP_LEFT = 3;
    static final int POS_TOP_RIGHT = 4;
    static final int POS_LEFT_EDGE = 5;
    static final int POS_RIGHT_EDGE = 6;
    static final int POS_BOTTOM_CENTRE = 7;

    /** Set by OverlayService when the cover is removed by shake x3. */
    static volatile long lastShakeOffAt = 0;
    static volatile boolean running = false;

    private WindowManager wm;
    private final java.util.ArrayList<View> zoneViews = new java.util.ArrayList<>();
    private boolean cornersAdded = false;
    private SensorManager sensorManager;
    private boolean sensorOn = false;
    private float density = 1f;
    // Live swipe settings, loaded from prefs in rearm().
    private int zoneWdp = DEF_ZONE_W_DP;
    private int zoneHdp = DEF_ZONE_H_DP;
    private int zonePos = POS_BOTH_BOTTOM;
    private int zoneXoffDp = 0;
    private int zoneYoffDp = 0;
    private int swipeDir = DIR_UP;
    private int swipeMinDp = DEF_SWIPE_MIN_DP;
    private int swipeMaxMs = DEF_SWIPE_MAX_SEC * 1000;
    private boolean showOutline = false;

    private final SensorEventListener shakeOnListener = new SensorEventListener() {
        private long lastSpike = 0;
        private long firstSpike = 0;
        private int spikes = 0;
        @Override public void onSensorChanged(SensorEvent e) {
            float x = e.values[0], y = e.values[1], z = e.values[2];
            double g = Math.sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH;
            long now = System.currentTimeMillis();
            if (g > 2.5 && now - lastSpike > 400) {
                lastSpike = now;
                if (spikes == 0 || now - firstSpike > 2500) { spikes = 1; firstSpike = now; }
                else spikes++;
                if (spikes >= 3) {
                    spikes = 0;
                    if (!OverlayService.coverVisible
                            && now - lastShakeOffAt > 3000) {
                        showCover();
                    }
                }
            }
        }
        @Override public void onAccuracyChanged(Sensor s, int accuracy) { }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action) || ACTION_DISABLE.equals(action)) {
            if (ACTION_DISABLE.equals(action)) {
                getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                        .edit().putBoolean(MainActivity.KEY_ENABLED, false).apply();
            }
            disableAndStop();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE_COVER.equals(action)) {
            toggleCover();
            return START_STICKY;
        }
        // ARM (or restart with a null intent): re-read prefs and re-arm.
        SharedPreferences p = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        if (!p.getBoolean(MainActivity.KEY_ENABLED, true)) {
            disableAndStop();
            return START_NOT_STICKY;
        }
        density = getResources().getDisplayMetrics().density;
        createChannel();
        startForeground(NOTIF_ID, buildNotification());
        rearm(p);
        running = true;
        return START_STICKY;
    }

    private void rearm(SharedPreferences p) {
        // v2.7: load the swipe settings, then REBUILD the zones so a
        // change in the app applies live (MainActivity re-arms the
        // service whenever a setting changes; onStartCommand also
        // re-arms on restart). Removing first makes rearm idempotent.
        zoneWdp = clamp(p.getInt(MainActivity.KEY_ZONE_W, DEF_ZONE_W_DP), 10, 400);
        zoneHdp = clamp(p.getInt(MainActivity.KEY_ZONE_H, DEF_ZONE_H_DP), 10, 400);
        zonePos = clamp(p.getInt(MainActivity.KEY_ZONE_POS, POS_BOTH_BOTTOM), 0, 7);
        zoneXoffDp = clamp(p.getInt(MainActivity.KEY_ZONE_X, 0), -400, 400);
        zoneYoffDp = clamp(p.getInt(MainActivity.KEY_ZONE_Y, 0), -400, 400);
        swipeDir = clamp(p.getInt(MainActivity.KEY_SWIPE_DIR, DIR_UP), 0, 3);
        swipeMinDp = clamp(p.getInt(MainActivity.KEY_SWIPE_MIN, DEF_SWIPE_MIN_DP), 20, 200);
        swipeMaxMs = clamp(p.getInt(MainActivity.KEY_SWIPE_MAX_SEC, DEF_SWIPE_MAX_SEC), 1, 10) * 1000;
        showOutline = p.getBoolean(MainActivity.KEY_SHOW_OUTLINE, false);
        boolean edgeOn = p.getBoolean(MainActivity.KEY_EDGE, true);
        boolean shakeOn = p.getBoolean(MainActivity.KEY_SHAKE_ON, true);
        removeEdgeStrip();
        if (edgeOn) addEdgeStrip(); else removeEdgeStrip();
        if (shakeOn) startShakeListener(); else stopShakeListener();
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    // ---------- customisable swipe zones (v2.7) ----------
    // Placement is computed with Gravity.TOP|START and explicit x/y, so
    // every preset + the custom X/Y offsets are unambiguous. Base Y for
    // bottom presets keeps the zone's BOTTOM edge CORNER_BOTTOM_INSET_DP
    // above the very bottom (v2.6 fix: the system Home gesture owns the
    // very edge). X offset moves the zone right (positive) / left
    // (negative); Y offset moves it down (positive) / up (negative).
    // Zones are clamped on-screen so a bad offset cannot push a zone
    // off-screen entirely.
    private void addEdgeStrip() {
        if (cornersAdded) return;
        if (!android.provider.Settings.canDrawOverlays(this)
                && MaskAccessibilityService.instance == null) {
            // Without an overlay permission there is nowhere to put the zones.
            return;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        int w = Math.round(zoneWdp * density);
        int h = Math.round(zoneHdp * density);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int xOff = Math.round(zoneXoffDp * density);
        int yOff = Math.round(zoneYoffDp * density);
        int inset = Math.round(CORNER_BOTTOM_INSET_DP * density);
        int topYPx = Math.round(30 * density);
        // Each entry: {baseX, baseY} in px, before offsets + clamping.
        java.util.ArrayList<int[]> spots = new java.util.ArrayList<>();
        switch (zonePos) {
            case POS_BOTTOM_LEFT: spots.add(new int[]{0, screenH - h - inset}); break;
            case POS_BOTTOM_RIGHT: spots.add(new int[]{screenW - w, screenH - h - inset}); break;
            case POS_BOTH_BOTTOM:
                spots.add(new int[]{0, screenH - h - inset});
                spots.add(new int[]{screenW - w, screenH - h - inset});
                break;
            case POS_TOP_LEFT: spots.add(new int[]{0, topYPx}); break;
            case POS_TOP_RIGHT: spots.add(new int[]{screenW - w, topYPx}); break;
            case POS_LEFT_EDGE: spots.add(new int[]{0, (screenH - h) / 2}); break;
            case POS_RIGHT_EDGE: spots.add(new int[]{screenW - w, (screenH - h) / 2}); break;
            case POS_BOTTOM_CENTRE: spots.add(new int[]{(screenW - w) / 2, screenH - h - inset}); break;
            default: spots.add(new int[]{0, screenH - h - inset}); break;
        }
        try {
            for (int[] s : spots) {
                int x = Math.max(0, Math.min(screenW - w, s[0] + xOff));
                int y = Math.max(0, Math.min(screenH - h, s[1] + yOff));
                View zone = makeCornerZone();
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        w, h, type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.x = x;
                lp.y = y;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                }
                wm.addView(zone, lp);
                zoneViews.add(zone);
            }
            cornersAdded = true;
        } catch (Exception e) {
            removeEdgeStrip();
        }
    }

    /** One swipe zone view. FULLY INVISIBLE by default — no handle, no
     *  chevron, no background colour, no border (alpha 0). The view is
     *  still VISIBLE to the touch system and still receives touches, so
     *  the swipe works; there is simply nothing to see on screen, like
     *  the built-in Google Assistant corner swipe. When "Show zone
     *  outline" is ON in the app, the zone is drawn translucent red so
     *  the user can see exactly where it is while adjusting it. A swipe
     *  in the chosen direction toggles the cover; a plain tap does
     *  nothing. */
    private View makeCornerZone() {
        View zone = new View(this);
        if (showOutline) {
            zone.setBackgroundColor(Color.argb(90, 255, 60, 60));
            zone.setAlpha(1f);
        } else {
            zone.setBackgroundColor(Color.TRANSPARENT);
            zone.setAlpha(0f);
        }
        zone.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private float lastX, lastY;
            private long downAt;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        lastX = downX; lastY = downY; downAt = System.currentTimeMillis();
                        // v2.6 feedback: prove the zone received the touch.
                        // Record the time so the app's status line can show
                        // "Last swipe-zone touch", and buzz + toast so the
                        // user knows he is in the zone even though it is
                        // invisible (toast names the chosen direction).
                        getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                                .edit().putLong(MainActivity.KEY_LAST_TOUCH, downAt).apply();
                        try {
                            Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                            if (vib != null && vib.hasVibrator()) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    vib.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE));
                                } else {
                                    vib.vibrate(30);
                                }
                            }
                        } catch (Exception ignored) { }
                        Toast.makeText(ControlService.this,
                                "Swipe zone — swipe " + directionName(swipeDir), Toast.LENGTH_SHORT).show();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lastX = e.getRawX(); lastY = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_UP: {
                        // Primary movement in the chosen direction, and
                        // cross-axis drift below the limit. A tap (tiny
                        // movement) is ignored.
                        float primary;
                        float drift;
                        switch (swipeDir) {
                            case DIR_DOWN: primary = (lastY - downY) / density; drift = Math.abs(lastX - downX) / density; break;
                            case DIR_LEFT: primary = (downX - lastX) / density; drift = Math.abs(lastY - downY) / density; break;
                            case DIR_RIGHT: primary = (lastX - downX) / density; drift = Math.abs(lastY - downY) / density; break;
                            case DIR_UP:
                            default: primary = (downY - lastY) / density; drift = Math.abs(lastX - downX) / density; break;
                        }
                        long dt = System.currentTimeMillis() - downAt;
                        if (primary > swipeMinDp && drift < SWIPE_MAX_DRIFT_DP && dt < swipeMaxMs) {
                            toggleCover();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return true;
            }
        });
        return zone;
    }

    private static String directionName(int dir) {
        switch (dir) {
            case DIR_DOWN: return "down";
            case DIR_LEFT: return "left";
            case DIR_RIGHT: return "right";
            case DIR_UP:
            default: return "up";
        }
    }

    private void removeEdgeStrip() {
        if (wm != null) {
            for (View v : zoneViews) {
                try { wm.removeView(v); } catch (Exception ignored) { }
            }
        }
        zoneViews.clear();
        cornersAdded = false;
    }

    // ---------- shake-ON listener ----------
    private void startShakeListener() {
        if (sensorOn) return;
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) {
            Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (acc != null) {
                sensorManager.registerListener(shakeOnListener, acc, SensorManager.SENSOR_DELAY_UI);
                sensorOn = true;
            }
        }
    }

    private void stopShakeListener() {
        if (sensorOn && sensorManager != null) {
            sensorManager.unregisterListener(shakeOnListener);
            sensorOn = false;
        }
    }

    // ---------- cover toggle ----------
    private void toggleCover() {
        if (OverlayService.coverVisible) hideCover(); else showCover();
    }

    private void showCover() {
        SharedPreferences p = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        Intent i = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_SHOW);
        i.putExtra(OverlayService.EXTRA_IMAGE, p.getString(MainActivity.KEY_IMAGE, null));
        i.putExtra(OverlayService.EXTRA_OPACITY, p.getInt(MainActivity.KEY_OPACITY, 80));
        i.putExtra(OverlayService.EXTRA_AUTOOFF_MIN, p.getInt(MainActivity.KEY_AUTOOFF, 0));
        i.putExtra(OverlayService.EXTRA_SHAKE, p.getBoolean(MainActivity.KEY_SHAKE, true));
        i.putExtra(OverlayService.EXTRA_POWER, p.getBoolean(MainActivity.KEY_POWER, true));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
        else startService(i);
    }

    private void hideCover() {
        Intent i = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_HIDE);
        startService(i);
    }

    private void disableAndStop() {
        hideCover();
        removeEdgeStrip();
        stopShakeListener();
        running = false;
        stopForeground(true);
        stopSelf();
    }

    // ---------- notification ----------
    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Cover control",
                        NotificationManager.IMPORTANCE_DEFAULT));
            }
        }
    }

    private Notification buildNotification() {
        Intent openApp = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 10, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent toggleIntent = new Intent(this, ControlService.class).setAction(ACTION_TOGGLE_COVER);
        PendingIntent togglePi = PendingIntent.getService(this, 11, toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent disableIntent = new Intent(this, ControlService.class).setAction(ACTION_DISABLE);
        PendingIntent disablePi = PendingIntent.getService(this, 12, disableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setSmallIcon(android.R.drawable.ic_menu_gallery)
                .setContentTitle("CoverPhoto armed - swipe in your swipe zone or shake to toggle")
                .setContentText("Swipe in your swipe zone, or shake 3 times, to turn the cover on or off.")
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_menu_gallery, "Toggle cover", togglePi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disable app", disablePi)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .build();
    }

    @Override public void onDestroy() {
        removeEdgeStrip();
        stopShakeListener();
        running = false;
        super.onDestroy();
    }
}
