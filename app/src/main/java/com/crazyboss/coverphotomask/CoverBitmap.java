package com.crazyboss.coverphotomask;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import java.io.File;

/** Builds the cover image.
 *  bakeAlpha=true  -> the opacity is written into the pixels (used with the
 *                     trusted accessibility overlay, whose window alpha is 1).
 *                     At 100% the photo is composited over black INSIDE the
 *                     bitmap, so the result is guaranteed fully opaque.
 *  bakeAlpha=false -> returns the plain opaque photo; the caller applies
 *                     opacity through the window alpha instead. */
final class CoverBitmap {
    static Bitmap build(String path, int opacityPct, boolean bakeAlpha) {
        Bitmap src = decode(path);
        if (!bakeAlpha || opacityPct >= 100) {
            Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(Color.BLACK);
            c.drawBitmap(src, 0, 0, null);
            return out;
        }
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint();
        p.setAlpha(Math.max(10, Math.min(255, opacityPct * 255 / 100)));
        c.drawBitmap(src, 0, 0, p);
        return out;
    }

    private static Bitmap decode(String path) {
        Bitmap b = null;
        if (path != null && new File(path).exists()) b = BitmapFactory.decodeFile(path);
        if (b != null) return b;
        Bitmap ph = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(ph);
        c.drawColor(Color.rgb(16, 20, 30));
        Paint p = new Paint();
        p.setColor(Color.rgb(120, 140, 170));
        p.setTextSize(46);
        p.setAntiAlias(true);
        c.drawText("CoverPhoto Mask", 120, 640, p);
        return ph;
    }
}
