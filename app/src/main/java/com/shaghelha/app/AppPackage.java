package com.shaghelha.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** An app file chosen by the user: one APK, or a bundle (.apks / .xapk / .apkm) of several. */
final class AppPackage {
    static final class Part {
        final File file;
        final ApkInfo info;
        Part(File file, ApkInfo info) { this.file = file; this.info = info; }
    }

    static final class NotAnAppException extends IOException {
        NotAnAppException(String m) { super(m); }
    }

    private static final int MAX_MANIFEST = 16 << 20;

    final List<Part> parts = new ArrayList<>();
    final ApkInfo info;       // the base APK, with processor types merged from every part
    boolean hasExtraData;     // .obb files, which are not installed

    private AppPackage(ApkInfo info) { this.info = info; }

    static AppPackage open(File file, File workDir) throws IOException {
        List<Part> parts = new ArrayList<>();
        boolean obb = false;
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("AndroidManifest.xml") != null) {
                parts.add(new Part(file, readApk(zip)));
            } else {
                for (ZipEntry e : Collections.list(zip.entries())) {
                    String name = e.getName();
                    if (name.endsWith(".obb")) obb = true;
                    if (e.isDirectory() || !name.endsWith(".apk")) continue;
                    // bundletool archives also hold complete per-device copies of the app
                    if (name.startsWith("standalones/") || name.startsWith("instant/")) continue;
                    // Numbered output names: names inside the archive are never used as paths.
                    File out = new File(workDir, "part" + parts.size() + ".apk");
                    try (InputStream in = zip.getInputStream(e); OutputStream os = new FileOutputStream(out)) {
                        copy(in, os, Long.MAX_VALUE);
                    }
                    try (ZipFile inner = new ZipFile(out)) {
                        parts.add(new Part(out, readApk(inner)));
                    }
                }
            }
        }
        ApkInfo base = null;
        for (Part p : parts) {
            if (p.info.splitName == null) {
                if (base != null) throw new NotAnAppException("More than one app in the file");
                base = p.info;
            }
        }
        if (base == null) throw new NotAnAppException("No app in the file");
        AppPackage result = new AppPackage(base);
        result.hasExtraData = obb;
        for (Part p : parts) {
            if (!base.packageName.equals(p.info.packageName)) {
                throw new NotAnAppException("Parts of different apps");
            }
            result.parts.add(p);
        }
        for (Part p : parts) base.abis.addAll(p.info.abis);
        return result;
    }

    /** The files to install here: everything except parts made only for other processors. */
    List<File> filesFor(List<String> deviceAbis) {
        String best = null;
        for (String abi : deviceAbis) {
            if (info.abis.contains(abi)) { best = abi; break; }
        }
        List<File> out = new ArrayList<>();
        for (Part p : parts) {
            boolean base = p.info.splitName == null;
            if (base || p.info.abis.isEmpty() || p.info.abis.contains(best)) out.add(p.file);
        }
        return out;
    }

    private static ApkInfo readApk(ZipFile zip) throws IOException {
        ZipEntry m = zip.getEntry("AndroidManifest.xml");
        if (m == null) throw new NotAnAppException("No manifest");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = zip.getInputStream(m)) {
            copy(in, bytes, MAX_MANIFEST);
        }
        ApkInfo info = ManifestParser.parse(bytes.toByteArray());
        for (ZipEntry e : Collections.list(zip.entries())) {
            String[] path = e.getName().split("/");
            if (path.length == 3 && path[0].equals("lib") && path[2].endsWith(".so")) info.abis.add(path[1]);
        }
        return info;
    }

    static void copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[1 << 16];
        long total = 0;
        for (int n; (n = in.read(buf)) > 0; ) {
            total += n;
            if (total > limit) throw new IOException("Too large");
            out.write(buf, 0, n);
        }
    }
}
