package com.crazyboss.coverphotomask;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** CoverPhoto Mask - final.
 *  Shows a photo as a full-screen overlay that ignores ALL touches, so apps
 *  and automation underneath keep working normally.
 *  Remove the cover by TAPPING its notification, from this app (Hide), by the
 *  optional auto-off timer, or by restarting the phone (it never auto-starts). */
public class MainActivity extends Activity {
    static final String PREFS = "coverprefs";
    static final String KEY_IMAGE = "cover_image";
    static final String KEY_OPACITY = "cover_opacity";
    static final String KEY_AUTOOFF = "cover_autooff_min";
    static final String KEY_SHAKE = "cover_shake_off";
    static final String KEY_POWER = "cover_power_off";
    static final String KEY_EDGE = "cover_edge_swipe";
    static final String KEY_SHAKE_ON = "cover_shake_on";
    static final String KEY_ENABLED = "cover_enabled";
    static final String KEY_LAST_TOUCH = "cover_last_corner_touch";
    // v2.7 swipe-trigger customisation (read by ControlService in rearm()).
    static final String KEY_ZONE_W = "swipe_zone_w";       // dp, 10-400, default 200
    static final String KEY_ZONE_H = "swipe_zone_h";       // dp, 10-400, default 160
    static final String KEY_ZONE_POS = "swipe_zone_pos";   // 0-7, see ControlService POS_*, default 2 (both bottom)
    static final String KEY_ZONE_X = "swipe_zone_x";       // dp offset, -400..400, default 0
    static final String KEY_ZONE_Y = "swipe_zone_y";       // dp offset, -400..400, default 0
    static final String KEY_SWIPE_DIR = "swipe_dir";       // 0 up, 1 down, 2 left, 3 right; default 0
    static final String KEY_SWIPE_MIN = "swipe_min_dp";    // dp, 20-200, default 40
    static final String KEY_SWIPE_MAX_SEC = "swipe_max_sec"; // seconds, 1-10, default 3
    static final String KEY_SHOW_OUTLINE = "swipe_show_outline"; // default false
    private static final int REQ_PICK = 42;

    private SharedPreferences prefs;
    private ImageView preview;
    private TextView opacityVal;
    private TextView status;
    private SeekBar opacityBar;
    private int autoOffMin = 0;
    private final Button[] autoOffBtns = new Button[4];
    private final int[] autoOffVals = {0, 1, 5, 15};
    private Switch shakeSwitch;
    private Switch edgeSwitch;
    private Switch shakeOnSwitch;
    private Switch enabledSwitch;
    private EditText customTimeInput;
    private TextView aoStatus;
    private boolean customMode = false;
    private Switch powerSwitch;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        autoOffMin = prefs.getInt(KEY_AUTOOFF, 0);
        if (autoOffMin != 0 && autoOffMin != 1 && autoOffMin != 5 && autoOffMin != 15) customMode = true;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(13, 17, 23));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        scroll.addView(root);
        setContentView(scroll);

        TextView title = tv("CoverPhoto Mask", 26, Color.WHITE, true);
        root.addView(title);
        TextView sub = tv("A photo covers your whole screen while your automation keeps working underneath. "
                + "The photo ignores ALL touches - finger taps, scrolls and your automation's taps fall straight through. "
                + "At 100% opacity you see ONLY the photo, completely solid.", 14, Color.rgb(154, 164, 181), false);
        sub.setPadding(0, dp(6), 0, dp(14));
        root.addView(sub);

        // ---- master enable / disable ----
        enabledSwitch = new Switch(this);
        enabledSwitch.setText("CoverPhoto app ENABLED");
        enabledSwitch.setTextColor(Color.WHITE);
        enabledSwitch.setTextSize(16);
        enabledSwitch.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        enabledSwitch.setChecked(prefs.getBoolean(KEY_ENABLED, true));
        enabledSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(KEY_ENABLED, on).apply();
            if (on) {
                armControlService();
                Toast.makeText(this, "CoverPhoto enabled - corner swipe and shake are armed (cover stays off until you swipe/shake)", Toast.LENGTH_LONG).show();
            } else {
                Intent di = new Intent(this, ControlService.class).setAction(ControlService.ACTION_DISABLE);
                startService(di);
                Toast.makeText(this, "CoverPhoto disabled - cover removed, corner swipe and shake do nothing", Toast.LENGTH_LONG).show();
            }
            refreshStatus();
        });
        root.addView(enabledSwitch);
        TextView enNote = tv("OFF = cover removed, corner zones gone, shake ignored. ON again = corner swipe + shake re-armed, cover stays off until you swipe or shake.", 12, Color.rgb(154, 164, 181), false);
        root.addView(enNote);

        // ---- photo picker ----
        LinearLayout photoRow = new LinearLayout(this);
        photoRow.setOrientation(LinearLayout.HORIZONTAL);
        photoRow.setGravity(Gravity.CENTER_VERTICAL);
        preview = new ImageView(this);
        preview.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(64)));
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackgroundColor(Color.rgb(31, 41, 55));
        photoRow.addView(preview);
        Button pick = btn("Pick cover photo");
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pp.leftMargin = dp(12);
        pick.setLayoutParams(pp);
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK);
        });
        photoRow.addView(pick);
        root.addView(photoRow);

        // ---- opacity ----
        TextView opLabel = tv("Photo opacity (how solid the photo looks)", 15, Color.rgb(230, 237, 243), true);
        opLabel.setPadding(0, dp(20), 0, 0);
        root.addView(opLabel);
        opacityVal = tv("", 14, Color.rgb(88, 166, 255), true);
        root.addView(opacityVal);
        opacityBar = new SeekBar(this);
        opacityBar.setMax(90);
        int stored = prefs.getInt(KEY_OPACITY, 80);
        opacityBar.setProgress(Math.max(0, Math.min(90, stored - 10)));
        opacityBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int prog, boolean fromUser) { showOpacity(prog + 10); }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { prefs.edit().putInt(KEY_OPACITY, sb.getProgress() + 10).apply(); }
        });
        // keep the page scroll from stealing the slider drag
        opacityBar.setOnTouchListener((v, e) -> { v.getParent().requestDisallowInterceptTouchEvent(true); return false; });
        root.addView(opacityBar);
        showOpacity(stored);
        TextView opNote = tv("100% = only the photo, nothing behind it visible. For finger taps and scrolls to pass through "
                + "at high opacity, enable the accessibility service in step 2 - Android blocks them through a plain overlay above 80%. "
                + "Your automation's taps pass at every opacity either way.", 12, Color.rgb(154, 164, 181), false);
        root.addView(opNote);

        // ---- auto-off safety timer ----
        TextView aoLabel = tv("Safety: cover removes itself after", 15, Color.rgb(230, 237, 243), true);
        aoLabel.setPadding(0, dp(18), 0, dp(6));
        root.addView(aoLabel);
        LinearLayout aoRow = new LinearLayout(this);
        aoRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] aoNames = {"Never", "1 min", "5 min", "15 min"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(aoNames[i]);
            b.setTextSize(13);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                autoOffMin = autoOffVals[idx];
                customMode = false;
                prefs.edit().putInt(KEY_AUTOOFF, autoOffMin).apply();
                if (customTimeInput != null && customTimeInput.length() > 0) customTimeInput.setText("");
                paintAutoOff();
            });
            autoOffBtns[i] = b;
            aoRow.addView(b);
        }
        root.addView(aoRow);

        LinearLayout ctRow = new LinearLayout(this);
        ctRow.setOrientation(LinearLayout.HORIZONTAL);
        ctRow.setGravity(Gravity.CENTER_VERTICAL);
        ctRow.setPadding(0, dp(8), 0, 0);
        TextView ctLabel = tv("or your own time:", 13, Color.rgb(154, 164, 181), false);
        ctRow.addView(ctLabel);
        customTimeInput = new EditText(this);
        customTimeInput.setHint("minutes");
        customTimeInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        customTimeInput.setTextColor(Color.WHITE);
        customTimeInput.setHintTextColor(Color.rgb(110, 120, 135));
        customTimeInput.setTextSize(14);
        LinearLayout.LayoutParams ctp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ctp.leftMargin = dp(10);
        customTimeInput.setLayoutParams(ctp);
        if (customMode) customTimeInput.setText(String.valueOf(autoOffMin));
        customTimeInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable e) {
                String t = e.toString().trim();
                if (t.isEmpty()) { customMode = false; }
                else {
                    try {
                        int v = Integer.parseInt(t);
                        if (v > 0) {
                            customMode = true;
                            autoOffMin = Math.min(v, 720);
                            prefs.edit().putInt(KEY_AUTOOFF, autoOffMin).apply();
                        }
                    } catch (NumberFormatException ignored) { }
                }
                paintAutoOff();
            }
        });
        ctRow.addView(customTimeInput);
        TextView ctUnit = tv("minutes (max 720 = 12 hours)", 12, Color.rgb(154, 164, 181), false);
        ctUnit.setPadding(dp(8), 0, 0, 0);
        ctRow.addView(ctUnit);
        root.addView(ctRow);

        aoStatus = tv("", 13, Color.rgb(88, 166, 255), true);
        aoStatus.setPadding(0, dp(6), 0, 0);
        root.addView(aoStatus);
        paintAutoOff();

        // ---- emergency OFF switches (user-controlled toggles) ----
        TextView swLabel = tv("Emergency OFF switches (work without seeing the screen)", 15, Color.rgb(230, 237, 243), true);
        swLabel.setPadding(0, dp(18), 0, dp(4));
        root.addView(swLabel);
        shakeSwitch = new Switch(this);
        shakeSwitch.setText("Shake phone hard 3 times = cover OFF");
        shakeSwitch.setTextColor(Color.rgb(210, 220, 230));
        shakeSwitch.setTextSize(14);
        shakeSwitch.setChecked(prefs.getBoolean(KEY_SHAKE, true));
        shakeSwitch.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(KEY_SHAKE, on).apply());
        root.addView(shakeSwitch);
        powerSwitch = new Switch(this);
        powerSwitch.setText("Power button: screen ON 3 times fast = cover OFF");
        powerSwitch.setTextColor(Color.rgb(210, 220, 230));
        powerSwitch.setTextSize(14);
        powerSwitch.setChecked(prefs.getBoolean(KEY_POWER, true));
        powerSwitch.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(KEY_POWER, on).apply());
        root.addView(powerSwitch);

        // ---- ON triggers (work while the cover is off, no need to open the app) ----
        TextView onLabel = tv("Turn the cover ON again (without opening the app)", 15, Color.rgb(230, 237, 243), true);
        onLabel.setPadding(0, dp(18), 0, dp(4));
        root.addView(onLabel);
        edgeSwitch = new Switch(this);
        edgeSwitch.setText("Swipe up from a BOTTOM CORNER = cover on/off");
        edgeSwitch.setTextColor(Color.rgb(210, 220, 230));
        edgeSwitch.setTextSize(14);
        edgeSwitch.setChecked(prefs.getBoolean(KEY_EDGE, true));
        edgeSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(KEY_EDGE, on).apply();
            armControlService();
        });
        root.addView(edgeSwitch);
        TextView edgeNote = tv("Nothing visible in the corners — the zones are INVISIBLE, just like the built-in Google Assistant swipe-up. The full corner zone works, left or right: swipe up from a corner, more than a finger-width, to toggle. A plain tap does nothing, so it won't fire by accident. The invisible zones work because of the \"draw over other apps\" permission (button 1) — no new permission needed. Keep Google Assistant OFF, so the corners don't clash with it. IMPORTANT (v2.6): start the swipe a little ABOVE the very bottom edge, inside the corner — the system Home gesture owns the very edge and swallows a swipe that starts there. When your finger lands in a swipe zone the phone buzzes once and shows which way to swipe, so you know you found it. v2.7: size, position, direction and distance are all yours to set in \"Swipe trigger — customise it yourself\" below — turn \"Show zone outline\" ON to see the zone while you adjust it.", 12, Color.rgb(154, 164, 181), false);
        root.addView(edgeNote);
        shakeOnSwitch = new Switch(this);
        shakeOnSwitch.setText("Shake phone hard 3 times = cover ON");
        shakeOnSwitch.setTextColor(Color.rgb(210, 220, 230));
        shakeOnSwitch.setTextSize(14);
        shakeOnSwitch.setChecked(prefs.getBoolean(KEY_SHAKE_ON, true));
        shakeOnSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(KEY_SHAKE_ON, on).apply();
            armControlService();
        });
        root.addView(shakeOnSwitch);

        // ---- v2.7: swipe trigger — fully customisable ----
        TextView cuLabel = tv("Swipe trigger — customise it yourself", 15, Color.rgb(230, 237, 243), true);
        cuLabel.setPadding(0, dp(18), 0, dp(4));
        root.addView(cuLabel);
        TextView cuNote = tv("Set the swipe zone's size, position and swipe direction here. Every change applies live — no restart needed (the app re-arms the swipe service when you change a setting). Turn \"Show zone outline\" ON first so you can SEE the zone while you move it; turn it OFF for normal invisible use. Note: a very narrow zone (e.g. 10–20dp wide) is thinner than a fingertip, so it is harder to hit — use the outline and the buzz on touch-down to find it.", 12, Color.rgb(154, 164, 181), false);
        root.addView(cuNote);
        // Size: width x height (dp, 10-400).
        root.addView(numRow("Zone width (dp, 10–400):", KEY_ZONE_W, 200, 10, 400));
        root.addView(numRow("Zone height (dp, 10–400):", KEY_ZONE_H, 160, 10, 400));
        // Position preset spinner.
        final String[] posNames = {"Bottom-left corner", "Bottom-right corner", "Both bottom corners",
                "Top-left corner", "Top-right corner", "Left edge (centre)", "Right edge (centre)", "Bottom centre"};
        Spinner posSpinner = spinnerRow(root, "Zone position:", posNames,
                prefs.getInt(KEY_ZONE_POS, 2),
                pos -> { prefs.edit().putInt(KEY_ZONE_POS, pos).apply(); armControlService(); });
        // Custom X/Y offsets (dp, -400..400). +X moves right, +Y moves down.
        root.addView(numRow("X offset (dp, -400 to 400, + = right):", KEY_ZONE_X, 0, -400, 400));
        root.addView(numRow("Y offset (dp, -400 to 400, + = down):", KEY_ZONE_Y, 0, -400, 400));
        // Direction spinner.
        final String[] dirNames = {"Swipe up", "Swipe down", "Swipe left", "Swipe right"};
        Spinner dirSpinner = spinnerRow(root, "Swipe direction:", dirNames,
                prefs.getInt(KEY_SWIPE_DIR, 0),
                dir -> { prefs.edit().putInt(KEY_SWIPE_DIR, dir).apply(); armControlService(); });
        // Minimum swipe distance (dp, 20-200) and max swipe time (sec, 1-10).
        root.addView(numRow("Min. swipe distance (dp, 20–200):", KEY_SWIPE_MIN, 40, 20, 200));
        root.addView(numRow("Max. swipe time (seconds, 1–10):", KEY_SWIPE_MAX_SEC, 3, 1, 10));
        // Show zone outline.
        Switch outlineSwitch = new Switch(this);
        outlineSwitch.setText("Show zone outline (see the zone while adjusting)");
        outlineSwitch.setTextColor(Color.rgb(210, 220, 230));
        outlineSwitch.setTextSize(14);
        outlineSwitch.setChecked(prefs.getBoolean(KEY_SHOW_OUTLINE, false));
        outlineSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putBoolean(KEY_SHOW_OUTLINE, on).apply();
            armControlService();
            Toast.makeText(this, on
                    ? "Zone outline ON — the swipe zone is now a red box on screen. Turn it OFF when you are done adjusting."
                    : "Zone outline OFF — the zone is invisible again.", Toast.LENGTH_LONG).show();
        });
        root.addView(outlineSwitch);

        // ---- permissions ----
        Button perm = btn("1 - Allow \"draw over other apps\" (fallback mode)");
        perm.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        });
        LinearLayout.LayoutParams sp1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp1.topMargin = dp(22);
        perm.setLayoutParams(sp1);
        root.addView(perm);

        Button a11y = btn("2 - Enable accessibility (FULL touch pass-through)");
        a11y.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            startActivity(i);
            Toast.makeText(this, "Open \"CoverPhoto Mask\" in the list and turn it ON", Toast.LENGTH_LONG).show();
        });
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp2.topMargin = dp(10);
        a11y.setLayoutParams(sp2);
        root.addView(a11y);

        Button notif = btn("3 - Allow notifications (your OFF switch)");
        notif.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 43);
            } else {
                Intent i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                startActivity(i);
            }
        });
        LinearLayout.LayoutParams spn = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spn.topMargin = dp(10);
        notif.setLayoutParams(spn);
        root.addView(notif);

        // ---- show / hide ----
        Button show = btn("4 - SHOW COVER (start the mask)");
        show.setBackgroundColor(Color.rgb(35, 134, 54));
        show.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams sp3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp3.topMargin = dp(22);
        show.setLayoutParams(sp3);
        show.setOnClickListener(v -> {
            boolean a11yOn = MaskAccessibilityService.instance != null;
            if (!a11yOn && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "First tap button 1 (overlay permission) - or better, button 2 (accessibility)", Toast.LENGTH_LONG).show();
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "WARNING: notifications are OFF, so the cover notification (your OFF switch) will not appear. Shake the phone hard, or press Power 3 times fast, to remove the cover.", Toast.LENGTH_LONG).show();
            }
            int op = opacityBar.getProgress() + 10;
            prefs.edit().putInt(KEY_OPACITY, op).apply();
            Intent i = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_SHOW);
            i.putExtra(OverlayService.EXTRA_IMAGE, prefs.getString(KEY_IMAGE, null));
            i.putExtra(OverlayService.EXTRA_OPACITY, op);
            i.putExtra(OverlayService.EXTRA_AUTOOFF_MIN, autoOffMin);
            i.putExtra(OverlayService.EXTRA_SHAKE, shakeSwitch.isChecked());
            i.putExtra(OverlayService.EXTRA_POWER, powerSwitch.isChecked());
            if (!shakeSwitch.isChecked() && !powerSwitch.isChecked()) {
                Toast.makeText(this, "Note: shake and power switches are both OFF - remove the cover via the notification, the timer, or this app.", Toast.LENGTH_LONG).show();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i); else startService(i);
            armControlService(); // keep corner swipe + shake-ON armed so the cover can be turned off AND on again
            if (!a11yOn && op > 80) {
                Toast.makeText(this, "Cover ON. Note: above 80% Android blocks FINGER taps/scrolls in fallback mode - enable step 2 for full pass-through. Automation taps work.", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Cover is ON. To remove: swipe down and TAP the CoverPhoto notification.", Toast.LENGTH_LONG).show();
            }
        });
        root.addView(show);

        Button hide = btn("HIDE COVER (stop the mask)");
        hide.setOnClickListener(v -> {
            Intent i = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_HIDE);
            startService(i);
            Toast.makeText(this, "Cover removed", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams sp4 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp4.topMargin = dp(10);
        hide.setLayoutParams(sp4);
        root.addView(hide);

        status = tv("", 13, Color.rgb(210, 220, 230), false);
        status.setPadding(0, dp(18), 0, 0);
        root.addView(status);

        TextView note = tv("HOW TO REMOVE THE COVER (works even if the photo is pure black):\n"
                + "1) Swipe down from the very top of the screen - the notification panel always opens ABOVE the cover, normally.\n"
                + "2) Tap the \"CoverPhoto Mask is ON\" notification - the cover turns off immediately.\n"
                + "3) No notification? SHAKE the phone hard 3 times - cover off (if the shake switch above is ON).\n"
                + "4) Or press the Power button so the screen turns ON 3 times quickly - cover off (if the power switch above is ON).\n"
                + "5) Or restart the phone - the cover never starts by itself.\n"
                + "6) Swipe up from a BOTTOM CORNER - toggles the cover on/off (if the corner switch above is ON). Start the swipe a little ABOVE the very bottom edge, inside the corner.\n\n"
                + "TO TURN THE COVER BACK ON (without opening the app): swipe up from a bottom corner (starting a little above the very bottom edge), or shake the phone hard 3 times (if the shake-ON switch is ON). The app must be ENABLED and the cover photo chosen.\n\n"
                + "IMPORTANT: if your automation finds things by screenshot / image / colour matching, it will only see the photo. "
                + "Automation that taps by coordinates or UI elements works perfectly behind the mask.",
                12, Color.rgb(154, 164, 181), false);
        note.setPadding(0, dp(14), 0, 0);
        root.addView(note);

        refreshPreview();
        if (prefs.getBoolean(KEY_ENABLED, true)) armControlService();
    }

    /** (Re)start the armed control service (corner zones + shake-ON). No-op
     *  when the app is disabled. Safe to call repeatedly — the service
     *  re-reads the prefs and re-arms. */
    private void armControlService() {
        if (!prefs.getBoolean(KEY_ENABLED, true)) return;
        Intent i = new Intent(this, ControlService.class).setAction(ControlService.ACTION_ARM);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i); else startService(i);
    }

    private void paintAutoOff() {
        for (int i = 0; i < 4; i++) {
            boolean sel = !customMode && autoOffVals[i] == autoOffMin;
            autoOffBtns[i].setBackgroundColor(sel ? Color.rgb(31, 111, 235) : Color.rgb(33, 38, 45));
            autoOffBtns[i].setTextColor(sel ? Color.WHITE : Color.rgb(200, 210, 220));
        }
        if (aoStatus != null) {
            aoStatus.setText(autoOffMin <= 0
                    ? "Auto-off: NEVER - cover stays until you remove it"
                    : "Auto-off: cover removes itself after " + autoOffMin + (autoOffMin == 1 ? " minute" : " minutes"));
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshStatus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        refreshPreview();
    }

    private void refreshStatus() {
        if (status == null) return;
        boolean perm = Settings.canDrawOverlays(this);
        boolean a11yOn = MaskAccessibilityService.instance != null;
        boolean notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        long lastTouch = prefs.getLong(KEY_LAST_TOUCH, 0);
        String lastTouchStr = lastTouch <= 0
                ? "never — if you swipe a zone and this stays 'never', the swipe zone never received the touch"
                : new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(lastTouch));
        status.setText("App enabled: " + (prefs.getBoolean(KEY_ENABLED, true) ? "YES" : "NO - corner swipe and shake do nothing")
                + "\nArmed: corner swipe " + (prefs.getBoolean(KEY_EDGE, true) ? "ON" : "off")
                + " | shake-ON " + (prefs.getBoolean(KEY_SHAKE_ON, true) ? "ON" : "off")
                + " | shake-OFF " + (prefs.getBoolean(KEY_SHAKE, true) ? "ON" : "off")
                + " | power-OFF " + (prefs.getBoolean(KEY_POWER, true) ? "ON" : "off")
                + "\nLast swipe-zone touch: " + lastTouchStr
                + "\nNotifications (OFF switch): " + (notifOk ? "allowed" : "NOT allowed - tap button 3!")
                + "\nMode: " + (a11yOn
                        ? "FULL - accessibility ON (taps + scrolls pass at any opacity)"
                        : "FALLBACK - accessibility OFF (automation taps always pass; finger taps/scrolls up to 80%)")
                + "\nOverlay permission: " + (perm ? "allowed" : "not allowed (only needed for fallback)")
                + "\nCover photo: " + (prefs.getString(KEY_IMAGE, null) != null ? "chosen" : "not chosen yet (a placeholder will show)"));
    }

    private void refreshPreview() {
        String path = prefs.getString(KEY_IMAGE, null);
        if (path != null && new File(path).exists()) preview.setImageBitmap(BitmapFactory.decodeFile(path));
    }

    private void showOpacity(int pct) {
        opacityVal.setText(pct + "%" + (pct >= 100 ? " - completely solid, only the photo" : " - photo strength"));
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                File out = new File(getFilesDir(), "cover.jpg");
                InputStream in = getContentResolver().openInputStream(data.getData());
                FileOutputStream fos = new FileOutputStream(out);
                byte[] buf = new byte[8192];
                int n;
                while (in != null && (n = in.read(buf)) > 0) fos.write(buf, 0, n);
                if (in != null) in.close();
                fos.close();
                prefs.edit().putString(KEY_IMAGE, out.getAbsolutePath()).apply();
                refreshPreview();
                refreshStatus();
                Toast.makeText(this, "Cover photo saved", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Could not read that photo", Toast.LENGTH_LONG).show();
            }
        }
    }

    // ---------- v2.7 swipe-customisation helpers ----------
    /** A labelled number field bound to a pref, clamped to [min, max].
     *  Empty or invalid text is ignored (with a Toast) and never crashes;
     *  a valid value is saved and the swipe service is re-armed live. */
    private LinearLayout numRow(String label, final String key, int def, final int min, final int max) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, 0);
        TextView l = tv(label, 13, Color.rgb(210, 220, 230), false);
        row.addView(l);
        final EditText in = new EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        in.setTextColor(Color.WHITE);
        in.setTextSize(14);
        in.setText(String.valueOf(prefs.getInt(key, def)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(10);
        in.setLayoutParams(lp);
        in.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable e) {
                String t = e.toString().trim();
                if (t.isEmpty() || t.equals("-")) return; // still typing
                try {
                    int v = Integer.parseInt(t);
                    int clamped = Math.max(min, Math.min(max, v));
                    if (prefs.getInt(key, Integer.MIN_VALUE) != clamped) {
                        prefs.edit().putInt(key, clamped).apply();
                        armControlService();
                    }
                    if (v != clamped) Toast.makeText(MainActivity.this,
                            "Clamped to " + clamped + " (allowed " + min + "–" + max + ")", Toast.LENGTH_SHORT).show();
                } catch (NumberFormatException ex) {
                    Toast.makeText(MainActivity.this, "Not a number — ignored", Toast.LENGTH_SHORT).show();
                }
            }
        });
        row.addView(in);
        return row;
    }

    /** A labelled spinner bound to a pref (stored as the selected index). */
    private Spinner spinnerRow(LinearLayout root, String label, String[] items, int selected,
                               final java.util.function.IntConsumer onPick) {
        TextView l = tv(label, 13, Color.rgb(210, 220, 230), false);
        l.setPadding(0, dp(8), 0, 0);
        root.addView(l);
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setSelection(Math.max(0, Math.min(items.length - 1, selected)));
        final boolean[] first = {true};
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View v, int pos, long id) {
                if (first[0]) { first[0] = false; return; } // ignore the initial selection
                onPick.accept(pos);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        root.addView(sp);
        return sp;
    }

    // ---------- small UI helpers ----------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView tv(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button btn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        return b;
    }
}
