package com.shaghelha.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Compares an app with a phone. Free of Android classes so it can be unit tested. */
final class Checker {
    interface Device {
        int sdk();
        List<String> abis();
        boolean hasFeature(String name);
        boolean hasLibrary(String name);
        boolean hasPlayServices();
        int glEsVersion();
    }

    enum Verdict { OK, WARN, BLOCKED }

    static final class Result {
        Verdict verdict = Verdict.OK;
        final List<String> blockers = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
    }

    private static final String[] ANDROID = {"4.4", "4.4W", "5.0", "5.1", "6", "7.0", "7.1", "8.0",
            "8.1", "9", "10", "11", "12", "12L", "13", "14", "15", "16", "17"};

    static String androidName(int sdk) {
        int i = sdk - 19;
        if (i < 0) return "أقدم من 4.4";
        return i < ANDROID.length ? ANDROID[i] : "أحدث من 17";
    }

    static Result check(ApkInfo app, Device d) {
        Result r = new Result();
        if (app.minSdkCodename != null) {
            r.blockers.add("التطبيق مبني لنسخة تجريبية من أندرويد (" + app.minSdkCodename + ").");
        } else if (app.minSdk > d.sdk()) {
            r.blockers.add("إصدار أندرويد قديم: التطبيق يحتاج أندرويد " + androidName(app.minSdk)
                    + " أو أحدث، وجوالك أندرويد " + androidName(d.sdk())
                    + ". جرّب تحديث النظام أو ابحث عن نسخة أقدم من التطبيق.");
        }
        // Android 14 refuses apps targeting below 23, Android 15 and later below 24.
        int floor = d.sdk() >= 35 ? 24 : d.sdk() == 34 ? 23 : 0;
        if (app.targetSdk < floor) {
            r.blockers.add("التطبيق قديم جدًا، ونظام جوالك الحديث يرفض تثبيته. ابحث عن نسخة أحدث منه.");
        }
        if (!app.abis.isEmpty() && !intersects(app.abis, d.abis())) r.blockers.add(abiMessage(app, d));
        if (app.testOnly) r.blockers.add("هذه نسخة اختبار للمطورين، والنظام يرفض تثبيتها.");
        for (String lib : app.requiredLibraries) {
            if (!d.hasLibrary(lib)) r.blockers.add("مكتبة نظام ناقصة في جوالك: " + lib);
        }

        for (String f : app.requiredFeatures) {
            if (!d.hasFeature(f)) {
                r.warnings.add("التطبيق يطلب ميزة غير موجودة في جوالك: " + featureName(f)
                        + ". قد يتثبّت، لكن ما يعتمد عليها لن يعمل.");
            }
        }
        if (app.glEsVersion > d.glEsVersion()) {
            r.warnings.add("معالج الرسوميات أقدم مما يطلبه التطبيق، فقد لا يعمل جيدًا.");
        }
        if (app.needsPlayServices && !d.hasPlayServices()) {
            r.warnings.add("التطبيق يستخدم خدمات جوجل، وهي غير موجودة في جوالك.");
        }
        if (!r.blockers.isEmpty()) r.verdict = Verdict.BLOCKED;
        else if (!r.warnings.isEmpty()) r.verdict = Verdict.WARN;
        return r;
    }

    /** A lone base APK whose other parts are missing. Kept apart: the app may suit the phone. */
    static boolean isIncomplete(AppPackage p) {
        return p.info.splitRequired && p.parts.size() == 1;
    }

    private static String abiMessage(ApkInfo app, Device d) {
        boolean appArm64 = app.abis.contains("arm64-v8a"), appArm32 = app.abis.contains("armeabi-v7a")
                || app.abis.contains("armeabi");
        boolean devArm64 = d.abis().contains("arm64-v8a"), devArm32 = d.abis().contains("armeabi-v7a");
        if (appArm64 && devArm32) {
            return "نظام جوالك 32 بت، وهذا الملف مخصص لنظام 64 بت فقط. ابحث عن ملف من نوع armeabi-v7a، وإن لم يوجد فلن يعمل على هذا الجوال.";
        }
        if (appArm32 && devArm64) {
            return "نظام جوالك 64 بت فقط، وهذا الملف مخصص لنظام 32 بت. ابحث عن ملف من نوع arm64-v8a.";
        }
        return "نوع المعالج مختلف: الملف مخصص لـ " + app.abis + "، وجوالك يدعم " + d.abis() + ".";
    }

    private static boolean intersects(Iterable<String> a, List<String> b) {
        for (String s : a) if (b.contains(s)) return true;
        return false;
    }

    private static final List<String[]> FEATURES = Arrays.asList(
            new String[]{"android.hardware.camera", "الكاميرا"},
            new String[]{"android.hardware.nfc", "الاتصال القريب"},
            new String[]{"android.hardware.telephony", "الاتصال الهاتفي وشريحة الجوال"},
            new String[]{"android.hardware.sensor.gyroscope", "حساس الجيروسكوب"},
            new String[]{"android.hardware.sensor.compass", "حساس البوصلة"},
            new String[]{"android.hardware.sensor.accelerometer", "حساس الحركة"},
            new String[]{"android.hardware.sensor", "حساس"},
            new String[]{"android.hardware.bluetooth", "البلوتوث"},
            new String[]{"android.hardware.location", "تحديد الموقع"},
            new String[]{"android.hardware.fingerprint", "بصمة الإصبع"},
            new String[]{"android.hardware.vulkan", "رسوميات فولكان"},
            new String[]{"android.hardware.microphone", "الميكروفون"},
            new String[]{"android.hardware.type.watch", "نظام الساعات"},
            new String[]{"android.software.leanback", "نظام التلفاز"},
            new String[]{"android.hardware.type.automotive", "نظام السيارات"});

    private static String featureName(String f) {
        for (String[] e : FEATURES) if (f.startsWith(e[0])) return e[1] + " (" + f + ")";
        return f;
    }
}
