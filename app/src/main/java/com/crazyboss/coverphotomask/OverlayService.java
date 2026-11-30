package com.crazyboss.coverphotomask;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.ImageView;

import java.util.ArrayDeque;

/** Foreground service that owns the cover notification and the fallback
 *  (regular) overlay. The cover itself is drawn by MaskAccessibilityService
 *  when that service is enabled — a trusted overlay, so finger taps and
 *  scrolls pass through at ANY opacity. Otherwise this service draws a
 *  regular TYPE_APPLICATION_OVERLAY: automation taps always pass; finger
 *  taps/scrolls pass up to 80% opacity (Android 12+ rule).
 *
 *  WAYS TO REMOVE THE COVER (all handled here or via the notification):
 *   1. Tap the "CoverPhoto Mask is ON" notification.
 *   2. Shake the phone hard (3 strong shakes).
 *   3. Press the Power button so the screen turns on 3 times within 5 s.
 *   4. The auto-off timer chosen in the app.
 *   5. Open the app and tap HIDE (or restart the phone — it never auto-starts). */
public class OverlayService extends Service {
    public static final String ACTION_SHOW = "com.crazyboss.coverphotomask.SHOW";
    public static final String ACTION_HIDE = "com.crazyboss.coverphotomask.HIDE";
    public static final String EXTRA_IMAGE = "extra_image";
    public static final String EXTRA_OPACITY = "extra_opacity";
    public static final String EXTRA_AUTOOFF_MIN = "extra_autooff_min";
    public static final String EXTRA_SHAKE = "extra_shake";
    public static final String EXTRA_POWER = "extra_power";
    private static final String CHANNEL = "cover_state";
    private static final int NOTIF_ID = 77;

    /** True while the cover is showing (either overlay path). Read by
     *  ControlService to decide whether a bottom-corner swipe / shake-ON should
     *  show or hide the cover. */
    static volatile boolean coverVisible = false;

    private WindowManager wm;
    private ImageView coverView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoOff = new Runnable() {
        @Override public void run() { hideEverything(); }
    };

    // ---- escape listeners: shake + power x3 ----
    private SensorManager sensorManager;
    private final SensorEventListener shakeListener = new SensorEventListener() {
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
                if (spikes >= 3) { spikes = 0; ControlService.lastShakeOffAt = System.currentTimeMillis(); hideEverything(); }
            }
        }
        @Override public void onAccuracyChanged(Sensor s, int accuracy) { }
    };
    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() {
        private final ArrayDeque<Long> onTimes = new ArrayDeque<>();
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                long now = System.currentTimeMillis();
                onTimes.addLast(now);
                while (!onTimes.isEmpty() && now - onTimes.peekFirst() > 5000) onTimes.pollFirst();
                if (onTimes.size() >= 3) { onTimes.clear(); hideEverything(); }
            }
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_HIDE.equals(action)) {
            hideEverything();
            return START_NOT_STICKY;
        }
        SharedPreferences p = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        String path = intent != null && intent.hasExtra(EXTRA_IMAGE)
                ? intent.getStringExtra(EXTRA_IMAGE) : p.getString(MainActivity.KEY_IMAGE, null);
        int opacity = intent != null && intent.hasExtra(EXTRA_OPACITY)
                ? intent.getIntExtra(EXTRA_OPACITY, 80) : p.getInt(MainActivity.KEY_OPACITY, 80);
        int autoOffMin = intent != null && intent.hasExtra(EXTRA_AUTOOFF_MIN)
                ? intent.getIntExtra(EXTRA_AUTOOFF_MIN, 0) : 0;
        boolean shakeOn = intent != null && intent.hasExtra(EXTRA_SHAKE)
                ? intent.getBooleanExtra(EXTRA_SHAKE, true) : p.getBoolean(MainActivity.KEY_SHAKE, true);
        boolean powerOn = intent != null && intent.hasExtra(EXTRA_POWER)
                ? intent.getBooleanExtra(EXTRA_POWER, true) : p.getBoolean(MainActivity.KEY_POWER, true);

        createChannel();
        // The whole notification is the OFF switch: tapping it sends ACTION_HIDE.
        Intent hideIntent = new Intent(this, OverlayService.class).setAction(ACTION_HIDE);
        PendingIntent hidePi = PendingIntent.getService(this, 1, hideIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent disableIntent = new Intent(this, ControlService.class).setAction(ControlService.ACTION_DISABLE);
        PendingIntent disablePi = PendingIntent.getService(this, 2, disableIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_gallery)
                .setContentTitle("CoverPhoto Mask is ON - tap here to remove it")
                .setContentText("Only your photo is visible. Everything underneath keeps working.")
                .setContentIntent(hidePi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Remove cover", hidePi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disable app", disablePi)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .build();
        startForeground(NOTIF_ID, n);

        showCover(path, opacity);
        coverVisible = true;
        startEscapeListeners(shakeOn, powerOn);

        handler.removeCallbacks(autoOff);
        if (autoOffMin > 0) handler.postDelayed(autoOff, autoOffMin * 60_000L);
        return START_NOT_STICKY;
    }

    private boolean sensorOn = false;
    private boolean receiverOn = false;

    private void startEscapeListeners(boolean shake, boolean power) {
        stopEscapeListeners();
        if (shake) {
            sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
            if (sensorManager != null) {
                Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (acc != null) { sensorManager.registerListener(shakeListener, acc, SensorManager.SENSOR_DELAY_UI); sensorOn = true; }
            }
        }
        if (power) {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(powerReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(powerReceiver, f);
            }
            receiverOn = true;
        }
    }

    private void stopEscapeListeners() {
        if (sensorOn && sensorManager != null) { sensorManager.unregisterListener(shakeListener); sensorOn = false; }
        if (receiverOn) { try { unregisterReceiver(powerReceiver); } catch (Exception ignored) { } receiverOn = false; }
    }

    private void hideEverything() {
        coverVisible = false;
        handler.removeCallbacks(autoOff);
        stopEscapeListeners();
        removeOwnCover();
        if (MaskAccessibilityService.instance != null) MaskAccessibilityService.instance.hideCover();
        stopForeground(true);
        stopSelf();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Cover state", NotificationManager.IMPORTANCE_DEFAULT));
            }
        }
    }

    private void showCover(String path, int opacity) {
        // Preferred: trusted accessibility overlay (touches pass at any opacity)
        if (MaskAccessibilityService.instance != null) {
            removeOwnCover();
            MaskAccessibilityService.instance.showCover(path, opacity);
            return;
        }
        // Fallback: regular app overlay (window alpha carries the opacity)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return; }
        removeOwnCover();
        coverView = new ImageView(this);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setImageBitmap(CoverBitmap.build(path, 100, false));
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.alpha = Math.max(0.10f, Math.min(1.0f, opacity / 100f));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        try { wm.addView(coverView, lp); } catch (Exception e) { coverView = null; stopSelf(); }
    }

    private void removeOwnCover() {
        if (coverView != null && wm != null) {
            try { wm.removeView(coverView); } catch (Exception ignored) { }
            coverView = null;
        }
    }

    @Override public void onDestroy() {
        coverVisible = false;
        handler.removeCallbacks(autoOff);
        stopEscapeListeners();
        removeOwnCover();
        super.onDestroy();
    }
}
