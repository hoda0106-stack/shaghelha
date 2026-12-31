package com.shaghelha.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The list of web versions: a built-in one plus the sites the user added. */
final class WebApps {
    static final class Site {
        final String name, url, search;
        final boolean custom;
        Site(String name, String url, String search, boolean custom) {
            this.name = name; this.url = url; this.search = search; this.custom = custom;
        }
    }

    private static final String[][] BUILT_IN = {
            {"ميوز", "https://muse.ai/", "muse meta ميتا", ""},
            {"شات جي بي تي", "https://chatgpt.com/", "chatgpt openai", "com.openai.chatgpt"},
            {"كلود", "https://claude.ai/", "claude anthropic", "com.anthropic.claude"},
            {"جيميناي", "https://gemini.google.com/", "gemini google جوجل", "com.google.android.apps.bard"},
            {"يوتيوب", "https://m.youtube.com/", "youtube", "com.google.android.youtube"},
            {"فيسبوك", "https://m.facebook.com/", "facebook", "com.facebook.katana"},
            {"إنستغرام", "https://www.instagram.com/", "instagram انستا انستقرام", "com.instagram.android"},
            {"تيك توك", "https://www.tiktok.com/", "tiktok", "com.zhiliaoapp.musically"},
            {"إكس (تويتر)", "https://x.com/", "x twitter", "com.twitter.android"},
            {"تيليجرام", "https://web.telegram.org/", "telegram تلغرام", "org.telegram.messenger"},
            {"سبوتيفاي", "https://open.spotify.com/", "spotify", "com.spotify.music"},
    };

    private final SharedPreferences prefs;

    WebApps(Context c) { prefs = c.getSharedPreferences("sites", Context.MODE_PRIVATE); }

    List<Site> all() {
        List<Site> out = new ArrayList<>();
        for (String[] s : BUILT_IN) out.add(new Site(s[0], s[1], s[2], false));
        out.addAll(custom());
        return out;
    }

    static Site forPackage(String packageName) {
        for (String[] s : BUILT_IN) {
            if (s[3].equals(packageName)) return new Site(s[0], s[1], s[2], false);
        }
        return null;
    }

    static boolean matches(Site s, String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        return (s.name + " " + s.url + " " + s.search).toLowerCase(Locale.ROOT).contains(q);
    }

    void add(String name, String url) {
        List<Site> list = custom();
        list.add(new Site(name, url, "", true));
        save(list);
    }

    void remove(Site site) {
        List<Site> list = custom();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equals(site.name) && list.get(i).url.equals(site.url)) {
                list.remove(i);
                break;
            }
        }
        save(list);
    }

    /** Completes and checks a typed address; null when it is not a web address. */
    static String normalize(String typed) {
        String s = typed.trim();
        if (s.isEmpty()) return null;
        if (!s.contains("://")) s = "https://" + s;
        try {
            URI u = new URI(s);
            String scheme = u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) return null;
            return u.getHost() != null && u.getHost().contains(".") ? s : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private List<Site> custom() {
        List<Site> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("custom", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Site(o.getString("name"), o.getString("url"), "", true));
            }
        } catch (JSONException e) {
            // Only this class writes the value; an unreadable one means no saved sites.
        }
        return out;
    }

    private void save(List<Site> list) {
        JSONArray a = new JSONArray();
        try {
            for (Site s : list) a.put(new JSONObject().put("name", s.name).put("url", s.url));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.edit().putString("custom", a.toString()).apply();
    }
}
