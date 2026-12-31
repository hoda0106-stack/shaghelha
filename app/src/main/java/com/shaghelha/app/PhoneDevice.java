package com.shaghelha.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Arrays;
import java.util.List;

/** The phone this app runs on. */
final class PhoneDevice implements Checker.Device {
    private final Context c;

    PhoneDevice(Context c) { this.c = c; }

    @Override public int sdk() { return Build.VERSION.SDK_INT; }
    @Override public List<String> abis() { return Arrays.asList(Build.SUPPORTED_ABIS); }
    @Override public boolean hasFeature(String name) { return c.getPackageManager().hasSystemFeature(name); }

    @Override public boolean hasLibrary(String name) {
        // Android itself supplies these to older apps even though it does not list them all.
        if (name.startsWith("android.test.") || name.equals("org.apache.http.legacy")) return true;
        String[] libs = c.getPackageManager().getSystemSharedLibraryNames();
        return libs == null || Arrays.asList(libs).contains(name);
    }

    @Override public boolean hasPlayServices() {
        try {
            return c.getPackageManager().getApplicationInfo("com.google.android.gms", 0).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override public int glEsVersion() {
        return ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getDeviceConfigurationInfo().reqGlEsVersion;
    }

    String describe() {
        boolean os64 = Build.SUPPORTED_64_BIT_ABIS.length > 0;
        String arch = String.valueOf(System.getProperty("os.arch"));
        String bits = os64 ? "64 بت"
                : arch.startsWith("armv8") || arch.equals("aarch64") ? "32 بت (المعالج نفسه 64 بت)" : "32 بت";
        return "الموديل: " + Build.MANUFACTURER + " " + Build.MODEL
                + "\nأندرويد: " + Build.VERSION.RELEASE
                + "\nالنظام: " + bits
                + "\nأنواع الملفات المناسبة: " + String.join("، ", Build.SUPPORTED_ABIS)
                + "\nخدمات جوجل: " + (hasPlayServices() ? "موجودة" : "غير موجودة");
    }
}
