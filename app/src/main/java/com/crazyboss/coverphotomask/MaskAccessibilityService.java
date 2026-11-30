package com.crazyboss.coverphotomask;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ImageView;

/** Trusted-overlay provider. Android 12+ blocks finger touches (taps AND
 *  scrolls) that pass through ordinary app overlays above ~80% opacity
 *  ("untrusted touches"). Accessibility overlays are trusted, so with this
 *  service enabled the cover can be 100% solid AND still let every touch
 *  fall through. The service cannot read screen content
 *  (canRetrieveWindowContent=false in its config) — it only draws the photo. */
public class MaskAccessibilityService extends AccessibilityService {
    static MaskAccessibilityService instance;

    private WindowManager wm;
    private ImageView coverView;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        hideCover();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    void showCover(String imagePath, int opacityPct) {
        hideCover();
        coverView = new ImageView(this);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // NOTE: no background colour — a solid background here was the v1.1
        // bug that made every opacity look black/solid.
        coverView.setImageBitmap(CoverBitmap.build(imagePath, opacityPct, true));
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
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
        lp.alpha = 1.0f; // opacity lives in the pixels on this path
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        try { wm.addView(coverView, lp); } catch (Exception e) { coverView = null; }
    }

    void hideCover() {
        if (coverView != null && wm != null) {
            try { wm.removeView(coverView); } catch (Exception ignored) { }
            coverView = null;
        }
    }
}
