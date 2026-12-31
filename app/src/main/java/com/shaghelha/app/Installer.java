package com.shaghelha.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Hands the files to Android's installer, which always asks the user to confirm. */
final class Installer {
    static final String ACTION = "com.shaghelha.app.INSTALL_STATUS";

    static void install(Context c, String packageName, List<File> files) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(packageName);
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            for (int i = 0; i < files.size(); i++) {
                File f = files.get(i);
                try (InputStream in = new FileInputStream(f);
                     OutputStream out = s.openWrite("part" + i + ".apk", 0, f.length())) {
                    AppPackage.copy(in, out, Long.MAX_VALUE);
                    s.fsync(out);
                }
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            Intent status = new Intent(ACTION).setPackage(c.getPackageName());
            s.commit(PendingIntent.getBroadcast(c, id, status, flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            pi.abandonSession(id);
            throw e;
        }
    }

    static String explain(int status, String detail) {
        String d = detail == null ? "" : detail;
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) return "أُلغي التثبيت.";
        if (d.contains("VERSION_DOWNGRADE")) return "عندك نسخة أحدث من هذا التطبيق. احذفها أولًا إذا أردت النسخة الأقدم.";
        if (d.contains("UPDATE_INCOMPATIBLE") || status == PackageInstaller.STATUS_FAILURE_CONFLICT)
            return "عندك نسخة من التطبيق بتوقيع مختلف. قد يكون هذا الملف معدّلًا أو غير أصلي، فتأكد من مصدره.";
        if (d.contains("MISSING_SPLIT")) return "الملف ناقص. تحتاج الحزمة الكاملة من نوع apks أو xapk.";
        if (d.contains("NO_MATCHING_ABIS")) return "نوع المعالج لا يناسب هذا الملف.";
        if (d.contains("OLDER_SDK")) return "إصدار أندرويد في جوالك أقدم مما يحتاجه التطبيق.";
        if (status == PackageInstaller.STATUS_FAILURE_STORAGE) return "المساحة لا تكفي. فرّغ بعض المساحة وحاول مجددًا.";
        if (status == PackageInstaller.STATUS_FAILURE_BLOCKED) return "منع النظام أو برنامج الحماية هذا التثبيت.";
        if (status == PackageInstaller.STATUS_FAILURE_INVALID) return "الملف تالف أو غير موقّع بشكل صحيح.";
        if (status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) return "التطبيق غير متوافق مع جوالك.";
        return "فشل التثبيت." + (d.isEmpty() ? "" : "\n" + d);
    }
}
