package com.shaghelha.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What an app file declares about itself, gathered from one APK or merged from a bundle. */
final class ApkInfo {
    String packageName;
    String splitName;          // null for a base APK
    String versionName;
    int minSdk = 1;
    String minSdkCodename;     // set only for apps built against a preview Android
    int targetSdk;             // 0 until read; falls back to minSdk
    boolean splitRequired;
    boolean testOnly;
    boolean needsPlayServices;
    int glEsVersion;
    final List<String> requiredFeatures = new ArrayList<>();
    final List<String> requiredLibraries = new ArrayList<>();
    final Set<String> abis = new TreeSet<>();
}
