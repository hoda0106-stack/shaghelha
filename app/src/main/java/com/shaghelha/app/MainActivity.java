package com.shaghelha.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int PICK = 1, ALLOW_INSTALL = 2;
    private static final int GREEN = 0xFF1B7F3B, AMBER = 0xFF9A5B00, RED = 0xFFB3261E, GREY = 0xFF5F6368;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private PhoneDevice device;
    private WebApps webApps;
    private LinearLayout result, sites;
    private Button pick;
    private EditText search;
    private AppPackage current;
    private boolean busy;

    private final BroadcastReceiver installStatus = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) startActivity(confirm);
                return;
            }
            setBusy(false);
            if (status == PackageInstaller.STATUS_SUCCESS) {
                String pkg = i.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
                installed(pkg);
            } else {
                message("لم يتم التثبيت",
                        Installer.explain(status, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)));
            }
        }
    };

    @Override protected void attachBaseContext(Context base) {
        Configuration conf = new Configuration(base.getResources().getConfiguration());
        conf.setLocale(new Locale("ar"));    // also turns the whole screen right-to-left
        super.attachBaseContext(base.createConfigurationContext(conf));
    }

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")    // the flag exists from Android 13
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        device = new PhoneDevice(this);
        webApps = new WebApps(this);
        buildScreen();
        IntentFilter f = new IntentFilter(Installer.ACTION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(installStatus, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(installStatus, f, "com.shaghelha.app.permission.INTERNAL", null);
        if (state == null) clear(workDir());
    }

    @Override protected void onDestroy() {
        unregisterReceiver(installStatus);
        worker.shutdown();
        super.onDestroy();
    }

    // ---- Screen ----

    private void buildScreen() {
        LinearLayout root = column();
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));

        root.addView(text(getString(R.string.app_name), 28, getResources().getColor(R.color.primary), true));
        root.addView(text("اعرف لماذا لا يعمل التطبيق على جوالك، وشغّله بالطريقة الممكنة.", 15, GREY, false));

        LinearLayout phone = card(root, "جوالك");
        String info = device.describe();
        phone.addView(text(info, 15, Color.BLACK, false));
        phone.addView(button("نسخ المعلومات", false, v -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("phone", info));
            toast("تم النسخ");
        }));

        LinearLayout check = card(root, "افحص ملف تطبيق");
        check.addView(text("اختر ملفًا من نوع apk أو apks أو xapk أو apkm.", 15, GREY, false));
        pick = button("اختيار ملف", true, v -> pickFile());
        check.addView(pick);
        result = column();
        check.addView(result);

        LinearLayout web = card(root, "نسخ الويب");
        web.addView(text("تعمل من الإنترنت بدون تثبيت، حتى لو كان التطبيق غير متوافق.", 15, GREY, false));
        search = field("اكتب اسم التطبيق", InputType.TYPE_CLASS_TEXT);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { showSites(); }
        });
        web.addView(search);
        sites = column();
        web.addView(sites);
        web.addView(button("إضافة موقع", false, v -> addSite()));
        showSites();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFFF3F6F5);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void showSites() {
        sites.removeAllViews();
        String q = search.getText().toString();
        for (WebApps.Site s : webApps.all()) {
            if (WebApps.matches(s, q)) sites.addView(siteRow(s));
        }
        if (sites.getChildCount() == 0) {
            sites.addView(text("ليس في القائمة. ابحث عنه ثم أضف موقعه.", 15, GREY, false));
            sites.addView(button("البحث عن نسخة الويب", false, v -> searchWeb(q.trim())));
        }
    }

    private View siteRow(WebApps.Site s) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));

        TextView icon = text(WebLauncher.letter(s.name), 18, Color.WHITE, true);
        icon.setGravity(Gravity.CENTER);
        icon.setPadding(0, 0, 0, 0);
        icon.setBackground(rounded(WebLauncher.colorFor(s.name), 12));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView name = text(s.name, 16, Color.BLACK, false);
        name.setPadding(dp(12), 0, dp(4), 0);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        row.addView(small("فتح", v -> WebLauncher.open(this, s.url)));
        row.addView(small("أيقونة", v -> WebLauncher.addToHome(this, s)));
        if (s.custom) {
            row.addView(small("حذف", v -> new AlertDialog.Builder(this)
                    .setMessage("حذف «" + s.name + "» من القائمة؟")
                    .setPositiveButton("حذف", (d, w) -> { webApps.remove(s); showSites(); })
                    .setNegativeButton("إلغاء", null).show()));
        }
        return row;
    }

    private void addSite() {
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), 0);
        EditText name = field("الاسم", InputType.TYPE_CLASS_TEXT);
        name.setText(search.getText().toString().trim());
        EditText url = field("العنوان، مثل example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        form.addView(name);
        form.addView(url);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("إضافة موقع").setView(form)
                .setPositiveButton("إضافة", null).setNegativeButton("إلغاء", null).create();
        d.show();
        // Set after show() so that a mistake keeps the dialog open.
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            String u = WebApps.normalize(url.getText().toString());
            if (n.isEmpty()) { name.setError("اكتب الاسم"); return; }
            if (u == null) { url.setError("العنوان غير صحيح"); return; }
            webApps.add(n, u);
            search.setText("");
            d.dismiss();
            toast("تمت الإضافة");
        });
    }

    private void searchWeb(String name) {
        WebLauncher.open(this, "https://www.google.com/search?q=" + Uri.encode(name + " web app"));
    }

    // ---- Checking a file ----

    private void pickFile() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
        } catch (ActivityNotFoundException e) {
            toast("لا يوجد مدير ملفات على الجوال.");
        }
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        if (request == PICK && code == RESULT_OK && data != null && data.getData() != null) {
            check(data.getData());
        } else if (request == ALLOW_INSTALL && current != null
                && Build.VERSION.SDK_INT >= 26 && getPackageManager().canRequestPackageInstalls()) {
            install();
        }
    }

    private void check(Uri uri) {
        setBusy(true);
        current = null;
        result.removeAllViews();
        result.addView(text("جارٍ الفحص…", 16, GREY, false));
        worker.execute(() -> {
            AppPackage app = null;
            String error = null;
            try {
                File dir = workDir();
                clear(dir);
                File copy = new File(dir, "chosen");
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(copy)) {
                    if (in == null) throw new IOException("Cannot open");
                    AppPackage.copy(in, out, Long.MAX_VALUE);
                }
                app = AppPackage.open(copy, dir);
            } catch (IOException | RuntimeException e) {
                error = getCacheDir().getUsableSpace() < (50L << 20)
                        ? "المساحة لا تكفي لفحص الملف. فرّغ بعض المساحة وحاول مجددًا."
                        : "هذا ليس ملف تطبيق أندرويد سليمًا، أو أنه تالف أو مشفّر.";
            }
            AppPackage done = app;
            String failure = error;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                setBusy(false);
                current = done;
                if (done != null) showResult(done);
                else {
                    result.removeAllViews();
                    result.addView(text(failure, 16, RED, true));
                }
            });
        });
    }

    private void showResult(AppPackage app) {
        Checker.Result r = Checker.check(app.info, device);
        boolean incomplete = Checker.isIncomplete(app);
        result.removeAllViews();
        String title;
        int color;
        if (r.verdict == Checker.Verdict.BLOCKED) {
            title = "لا يمكن تثبيته على جوالك"; color = RED;
        } else if (incomplete) {
            title = "الملف ناقص"; color = AMBER;
        } else if (r.verdict == Checker.Verdict.WARN) {
            title = "يمكن محاولة تثبيته، مع ملاحظات"; color = AMBER;
        } else {
            title = "لا يوجد مانع ظاهر من التثبيت"; color = GREEN;
        }
        result.addView(text(title, 19, color, true));
        // The marks keep Latin names readable inside right-to-left text.
        result.addView(text("المعرّف: \u2068" + app.info.packageName + "\u2069"
                + (app.info.versionName == null ? "" : "\nالإصدار: \u2068" + app.info.versionName + "\u2069"),
                14, GREY, false));
        for (String s : r.blockers) result.addView(text("• " + s, 16, Color.BLACK, false));
        if (incomplete) {
            result.addView(text("• هذا جزء واحد من التطبيق. تحتاج الحزمة الكاملة من نوع apks أو xapk.",
                    16, Color.BLACK, false));
        }
        for (String s : r.warnings) result.addView(text("• " + s, 16, Color.BLACK, false));
        if (app.hasExtraData) {
            result.addView(text("• الحزمة فيها بيانات إضافية كبيرة لا يثبّتها «شغّلها»، فقد لا تعمل اللعبة كاملة.",
                    16, Color.BLACK, false));
        }

        if (r.verdict != Checker.Verdict.BLOCKED && !incomplete) {
            result.addView(text("ثبّت فقط ملفات من مصدر تثق به. هذا الفحص يخص التوافق، ولا يكشف الفيروسات.",
                    14, AMBER, false));
            result.addView(button("تثبيت", true, v -> install()));
        }
        WebApps.Site site = WebApps.forPackage(app.info.packageName);
        if (site != null) {
            result.addView(button("فتح نسخة الويب", false, v -> WebLauncher.open(this, site.url)));
        } else {
            result.addView(button("البحث عن نسخة الويب", false, v -> searchWeb(app.info.packageName)));
        }
    }

    // ---- Installing ----

    private void install() {
        if (current == null || busy) return;
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this).setTitle("نحتاج إذنك")
                    .setMessage("في الشاشة التالية فعّل السماح بتثبيت التطبيقات من «شغّلها»، ثم ارجع.")
                    .setPositiveButton("متابعة", (d, w) -> startActivityForResult(
                            new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())), ALLOW_INSTALL))
                    .setNegativeButton("إلغاء", null).show();
            return;
        }
        AppPackage app = current;
        setBusy(true);
        toast("جارٍ تجهيز التثبيت…");
        worker.execute(() -> {
            try {
                List<File> files = app.filesFor(device.abis());
                Installer.install(this, app.info.packageName, files);
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);
                    message("لم يتم التثبيت", "تعذّر تجهيز الملف. تأكد من وجود مساحة كافية وحاول مجددًا.");
                });
            }
        });
    }

    private void installed(String pkg) {
        current = null;
        result.removeAllViews();
        Intent open = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("تم التثبيت")
                .setMessage("ستجد التطبيق بين تطبيقاتك.").setNegativeButton("إغلاق", null);
        if (open != null) b.setPositiveButton("فتح", (d, w) -> startActivity(open));
        b.show();
    }

    private void setBusy(boolean on) {
        busy = on;
        pick.setEnabled(!on);
    }

    private File workDir() {
        File d = new File(getCacheDir(), "check");
        d.mkdirs();
        return d;
    }

    private static void clear(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
    }

    // ---- View helpers ----

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void message(String title, String body) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("حسنًا", null).show();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = column();
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        c.setBackground(rounded(Color.WHITE, 16));
        c.setElevation(dp(1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(14);
        parent.addView(c, p);
        c.addView(text(title, 19, Color.BLACK, true));
        return c;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(4), 0, dp(4));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setMinHeight(dp(48));
        return e;
    }

    private Button button(String label, boolean primary, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setMinHeight(dp(48));
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                primary ? getResources().getColor(R.color.primary) : 0xFFE0EEEB));
        b.setTextColor(primary ? Color.WHITE : getResources().getColor(R.color.primary));
        b.setOnClickListener(onClick);
        b.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    private Button small(String label, View.OnClickListener onClick) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setTextSize(15);
        b.setTextColor(getResources().getColor(R.color.primary));
        b.setMinWidth(dp(56));
        b.setMinimumWidth(dp(56));
        b.setMinHeight(dp(48));
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setOnClickListener(onClick);
        b.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        return b;
    }
}
