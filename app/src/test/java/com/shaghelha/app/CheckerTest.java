package com.shaghelha.app;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

public class CheckerTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private AppPackage open(String name) throws Exception {
        return AppPackage.open(new File(getClass().getResource("/" + name).toURI()), tmp.getRoot());
    }

    private static Checker.Device phone(int sdk, String... abis) {
        return new Checker.Device() {
            public int sdk() { return sdk; }
            public List<String> abis() { return Arrays.asList(abis); }
            public boolean hasFeature(String n) { return false; }
            public boolean hasLibrary(String n) { return false; }
            public boolean hasPlayServices() { return false; }
            public int glEsVersion() { return 0x30001; }
        };
    }

    private static final Checker.Device OLD32 = phone(29, "armeabi-v7a", "armeabi");
    private static final Checker.Device NEW64 = phone(34, "arm64-v8a", "armeabi-v7a", "armeabi");

    @Test public void compatible() throws Exception {
        AppPackage p = open("ok.apk");
        assertEquals("test.demo", p.info.packageName);
        assertEquals("1.2", p.info.versionName);
        assertEquals(21, p.info.minSdk);
        assertEquals(34, p.info.targetSdk);
        assertEquals(Checker.Verdict.OK, Checker.check(p.info, OLD32).verdict);
        assertFalse(Checker.isIncomplete(p));
    }

    @Test public void needsNewerAndroid() throws Exception {
        Checker.Result r = Checker.check(open("newer.apk").info, OLD32);
        assertEquals(Checker.Verdict.BLOCKED, r.verdict);
        assertTrue(r.blockers.get(0), r.blockers.get(0).contains("أندرويد 16 أو أحدث، وجوالك أندرويد 10"));
    }

    @Test public void sixtyFourBitOnly() throws Exception {
        ApkInfo app = open("arm64.apk").info;
        assertEquals(Checker.Verdict.OK, Checker.check(app, NEW64).verdict);
        Checker.Result r = Checker.check(app, OLD32);
        assertEquals(Checker.Verdict.BLOCKED, r.verdict);
        assertTrue(r.blockers.get(0).contains("32 بت"));
    }

    @Test public void missingFeaturesOnlyWarn() throws Exception {
        Checker.Result r = Checker.check(open("warn.apk").info, NEW64);
        assertEquals(Checker.Verdict.WARN, r.verdict);
        assertEquals(3, r.warnings.size());    // NFC, graphics, Play services; not the optional ones
    }

    @Test public void loneBaseIsIncomplete() throws Exception {
        assertTrue(Checker.isIncomplete(open("base.apk")));
    }

    @Test public void bundlePicksPartsForThePhone() throws Exception {
        AppPackage p = open("bundle.xapk");
        assertEquals(3, p.parts.size());
        assertFalse(Checker.isIncomplete(p));
        assertEquals(2, p.filesFor(NEW64.abis()).size());
        assertEquals(Checker.Verdict.BLOCKED, Checker.check(p.info, OLD32).verdict);
    }

    @Test public void oldTargetRefusedByNewAndroid() {
        ApkInfo a = new ApkInfo();
        a.targetSdk = 22;
        assertEquals(Checker.Verdict.BLOCKED, Checker.check(a, NEW64).verdict);
        assertEquals(Checker.Verdict.OK, Checker.check(a, OLD32).verdict);
    }

    @Test public void damagedManifestsNeverCrash() throws Exception {
        byte[] good;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(new File(getClass().getResource("/warn.apk").toURI()))) {
            good = z.getInputStream(z.getEntry("AndroidManifest.xml")).readAllBytes();
        }
        Random rnd = new Random(1);
        for (int i = 0; i < 20000; i++) {
            byte[] bad = good.clone();
            for (int k = 0; k < 4; k++) bad[rnd.nextInt(bad.length)] = (byte) rnd.nextInt();
            try { ManifestParser.parse(bad); } catch (IOException expected) { }
        }
    }

    @Test public void otherFilesAreRejected() throws Exception {
        File f = tmp.newFile("x.apk");
        Files.write(f.toPath(), "hello".getBytes());
        assertThrows(IOException.class, () -> AppPackage.open(f, tmp.getRoot()));
    }

    @Test public void addresses() {
        assertEquals("https://muse.ai", WebApps.normalize(" muse.ai "));
        assertNull(WebApps.normalize("javascript://x.com/%0aalert(1)"));
        assertNull(WebApps.normalize("hello world"));
        assertNull(WebApps.normalize("hello"));
    }
}
