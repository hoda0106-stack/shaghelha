package com.shaghelha.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Opens sites in the browser's app-like tab. An embedded WebView would hide the browser bar, but
 * Google and others refuse sign-in inside one, and passwords would pass through this app.
 */
final class WebLauncher {
    static void open(Context c, String url) {
        Bundle extras = new Bundle();
        extras.putBinder("android.support.customtabs.extra.SESSION", null);
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .putExtras(extras)
                .putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", c.getResources().getColor(R.color.primary))
                .putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        if (!(c instanceof MainActivity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(c, "لا يوجد متصفح على الجوال.", Toast.LENGTH_LONG).show();
        }
    }

    static void addToHome(Activity a, WebApps.Site site) {
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(a, "إضافة الأيقونة تحتاج أندرويد 8. افتح الموقع وأضفه من قائمة المتصفح.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        ShortcutManager sm = a.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(a, "شاشتك الرئيسية لا تسمح بإضافة الأيقونات.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent open = new Intent(a, WebLaunchActivity.class)
                .setAction(Intent.ACTION_VIEW).setData(Uri.parse(site.url));
        sm.requestPinShortcut(new ShortcutInfo.Builder(a, site.name + "|" + site.url)
                .setShortLabel(site.name)
                .setIcon(Icon.createWithAdaptiveBitmap(letterIcon(site.name)))
                .setIntent(open)
                .build(), null);
    }

    static Bitmap letterIcon(String name) {
        int size = 432;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(colorFor(name));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(180);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(letter(name), size / 2f, size / 2f - (p.ascent() + p.descent()) / 2, p);
        return bmp;
    }

    static String letter(String name) {
        return name.substring(0, name.offsetByCodePoints(0, 1));
    }

    static int colorFor(String name) {
        return Color.HSVToColor(new float[]{Math.floorMod(name.hashCode(), 360), 0.6f, 0.55f});
    }
}
