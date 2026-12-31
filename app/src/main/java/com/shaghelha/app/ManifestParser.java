package com.shaghelha.app;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Reads the compiled AndroidManifest.xml. PackageManager cannot be used for this: it returns
 * nothing for an app that needs a newer Android, which is exactly the case to explain.
 */
final class ManifestParser {
    private static final int NAME = 0x01010003, VALUE = 0x01010024, MIN_SDK = 0x0101020c,
            VERSION_NAME = 0x0101021c, TARGET_SDK = 0x01010270, TEST_ONLY = 0x01010272,
            GL_ES = 0x01010281, REQUIRED = 0x0101028e, SPLIT_REQUIRED = 0x01010591,
            REQUIRED_SPLIT_TYPES = 0x0101064e;
    private static final int TYPE_STRING = 3, TYPE_INT_FIRST = 0x10, TYPE_INT_LAST = 0x1f;

    private final ByteBuffer b;
    private String[] strings = new String[0];
    private int[] resIds = new int[0];
    private int attrStart, attrSize, attrCount;

    private ManifestParser(byte[] data) {
        b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    static ApkInfo parse(byte[] data) throws IOException {
        try {
            return new ManifestParser(data).run();
        } catch (BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException
                 | NegativeArraySizeException e) {
            throw new IOException("Damaged manifest", e);
        }
    }

    private ApkInfo run() throws IOException {
        if (b.getShort(0) != 0x0003) throw new IOException("Not a compiled manifest");
        ApkInfo info = new ApkInfo();
        int depth = 0;
        String parent = "";
        int pos = b.getShort(2) & 0xffff;
        while (pos + 8 <= b.limit()) {
            int type = b.getShort(pos) & 0xffff;
            int header = b.getShort(pos + 2) & 0xffff;
            int size = b.getInt(pos + 4);
            if (size < 8 || size > b.limit() - pos) throw new IOException("Bad chunk");
            if (type == 0x0001) {
                readStrings(pos);
            } else if (type == 0x0180) {
                resIds = new int[(size - header) / 4];
                for (int i = 0; i < resIds.length; i++) resIds[i] = b.getInt(pos + header + 4 * i);
            } else if (type == 0x0102) {
                int ext = pos + header;
                attrStart = ext + (b.getShort(ext + 8) & 0xffff);
                attrSize = b.getShort(ext + 10) & 0xffff;
                attrCount = b.getShort(ext + 12) & 0xffff;
                String tag = str(b.getInt(ext + 4));
                depth++;
                if (depth == 2) parent = tag;
                element(info, depth, parent, tag);
            } else if (type == 0x0103) {
                depth--;
            }
            pos += size;
        }
        if (info.packageName == null) throw new IOException("No package name");
        if (info.targetSdk == 0) info.targetSdk = info.minSdk;
        return info;
    }

    private void element(ApkInfo info, int depth, String parent, String tag) {
        if (depth == 1) {
            info.packageName = string(0, "package");
            info.splitName = string(0, "split");
            info.versionName = string(VERSION_NAME, null);
            String types = string(REQUIRED_SPLIT_TYPES, null);
            info.splitRequired |= bool(SPLIT_REQUIRED, false) || (types != null && !types.isEmpty());
        } else if (depth == 2 && "uses-sdk".equals(tag)) {
            info.minSdkCodename = string(MIN_SDK, null);
            info.minSdk = integer(MIN_SDK, 1);
            info.targetSdk = integer(TARGET_SDK, info.minSdk);
        } else if (depth == 2 && "uses-feature".equals(tag)) {
            if (!bool(REQUIRED, true)) return;
            String name = string(NAME, null);
            if (name != null) info.requiredFeatures.add(name);
            else info.glEsVersion = Math.max(info.glEsVersion, integer(GL_ES, 0));
        } else if (depth == 2 && "application".equals(tag)) {
            info.testOnly = bool(TEST_ONLY, false);
            info.splitRequired |= bool(SPLIT_REQUIRED, false);
        } else if (depth == 3 && "application".equals(parent)) {
            String name = string(NAME, null);
            if (name == null) return;
            if ("uses-library".equals(tag) && bool(REQUIRED, true)) {
                info.requiredLibraries.add(name);
            } else if ("meta-data".equals(tag)) {
                if ("com.google.android.gms.version".equals(name)) info.needsPlayServices = true;
                if ("com.android.vending.splits.required".equals(name)) {
                    info.splitRequired |= bool(VALUE, false);
                }
            }
        }
    }

    /** Offset of an attribute, found by resource id, or by name when the id is 0. */
    private int find(int id, String name) {
        for (int i = 0; i < attrCount; i++) {
            int at = attrStart + i * attrSize;
            int nameIndex = b.getInt(at + 4);
            boolean hit = id != 0
                    ? nameIndex >= 0 && nameIndex < resIds.length && resIds[nameIndex] == id
                    : name.equals(str(nameIndex));
            if (hit) return at;
        }
        return -1;
    }

    private String string(int id, String name) {
        int at = find(id, name);
        return at >= 0 && b.get(at + 15) == TYPE_STRING ? str(b.getInt(at + 16)) : null;
    }

    private int integer(int id, int fallback) {
        int at = find(id, null);
        if (at < 0) return fallback;
        int type = b.get(at + 15);
        return type >= TYPE_INT_FIRST && type <= TYPE_INT_LAST ? b.getInt(at + 16) : fallback;
    }

    private boolean bool(int id, boolean fallback) {
        return integer(id, fallback ? 1 : 0) != 0;
    }

    private String str(int i) {
        return i >= 0 && i < strings.length ? strings[i] : "";
    }

    private void readStrings(int pos) {
        int header = b.getShort(pos + 2) & 0xffff;
        int count = b.getInt(pos + 8);
        if (count < 0 || count > b.limit() / 4) throw new IllegalArgumentException("Bad count");
        boolean utf8 = (b.getInt(pos + 16) & 0x100) != 0;
        int data = pos + b.getInt(pos + 20);
        strings = new String[count];
        for (int i = 0; i < count; i++) {
            int p = data + b.getInt(pos + header + 4 * i);
            if (utf8) {
                p += (b.get(p) & 0x80) != 0 ? 2 : 1;            // length in characters, unused
                int len = b.get(p++) & 0xff;
                if ((len & 0x80) != 0) len = (len & 0x7f) << 8 | (b.get(p++) & 0xff);
                strings[i] = new String(b.array(), p, len, StandardCharsets.UTF_8);
            } else {
                int len = b.getShort(p) & 0xffff;
                p += 2;
                if ((len & 0x8000) != 0) {
                    len = (len & 0x7fff) << 16 | (b.getShort(p) & 0xffff);
                    p += 2;
                }
                strings[i] = new String(b.array(), p, len * 2, StandardCharsets.UTF_16LE);
            }
        }
    }
}
