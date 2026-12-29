package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Free playlists the household has added. Kept on the TV only. Links that carry a login are not taken. */
final class Playlists {
    static final int MOST = 2000;
    static long day = 24 * 3_600_000L, nap = 10 * 60_000L;
    private static final Object bell = new Object();
    private static JSONArray kept; // never changed once made, only replaced
    private static final Pattern LINK = Pattern.compile("https?://[^\\s'\"<>\\\\]{4,600}");
    private static final Pattern LOGIN = Pattern.compile("//[^/]*@|[?&](username|password|user|pass|pwd)=|/(get|player_api|panel_api|xmltv)\\.php", Pattern.CASE_INSENSITIVE);
    private static final Pattern MEMBER = Pattern.compile("https?://[^/]+/(live/|movie/|series/)?[^/]+/[^/]+/\\d+(\\.\\w+)?");
    private static final Pattern ATTR = Pattern.compile("([\\w-]+)=\"([^\"]*)\"");

    static final class Refused extends Exception {
        Refused(String why) { super(why); }
    }

    private Playlists() { }

    static boolean login(String url) { return LOGIN.matcher(url).find() || MEMBER.matcher(url.split("\\?")[0]).matches(); }

    private static File file(File dir) { return new File(dir, "playlists.json"); }

    static synchronized JSONArray all(File dir) {
        if (kept == null) try {
            kept = new JSONArray(new String(Files.readAllBytes(file(dir).toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            kept = new JSONArray();
        }
        return kept;
    }

    private static JSONObject get(File dir, String link) throws JSONException {
        JSONArray l = all(dir);
        for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optString("link").equals(link)) return l.getJSONObject(i);
        return null;
    }

    /** Puts a playlist in its place, or takes it out. False when it isn't there and may not be added. */
    private static synchronized boolean keep(File dir, String link, JSONObject add, boolean fresh) throws IOException, JSONException {
        JSONArray old = all(dir), out = new JSONArray();
        boolean there = false;
        for (int i = 0; i < old.length(); i++) {
            boolean it = old.getJSONObject(i).optString("link").equals(link);
            there |= it;
            if (!it) out.put(old.getJSONObject(i));
            else if (add != null) out.put(add);
        }
        if (!there && !fresh) return false;
        if (!there && add != null) out.put(add);
        File t = new File(dir, "playlists.tmp");
        Files.write(t.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
        if (!t.renameTo(file(dir))) throw new IOException("could not save the playlist");
        kept = out;
        return true;
    }

    static void remove(File dir, String link) throws IOException, JSONException { keep(dir, link, null, false); }

    /** Fetches a playlist and keeps its channels. Returns how many there are. */
    static int add(File dir, String link, long now) throws IOException, JSONException, Refused {
        link = link.trim().replaceFirst("^https?://github\\.com/([^/]+/[^/]+)/(blob|raw)/", "https://raw.githubusercontent.com/$1/"); // the file, not the page about it
        if (!LINK.matcher(link).matches()) throw new Refused("That isn’t a playlist link. It starts with http.");
        if (login(link)) throw new Refused("That link has a login in it. Only free playlists work here.");
        if (get(dir, link) == null && all(dir).length() >= 8) throw new Refused("That’s the most playlists it holds. Remove one first.");
        JSONObject p = parse(fetch(link), link);
        int n = p.getJSONArray("items").length();
        if (n == 0) throw new Refused(p.optInt("logins") > 0 ? "Those channels need a login. Only free playlists work here." : "No channels in that link.");
        keep(dir, link, p.put("at", now), true);
        synchronized (bell) { bell.notifyAll(); }
        return n;
    }

    /** What a phone or the player gets to see: the channels that play here. */
    static JSONObject shown(JSONObject p) throws JSONException {
        Set<String> dead = dead(p);
        JSONArray all = p.getJSONArray("items"), items = new JSONArray();
        for (int i = 0; i < all.length(); i++) if (!dead.contains(all.getJSONObject(i).getString("id"))) items.put(all.getJSONObject(i));
        return new JSONObject().put("name", p.getString("name")).put("link", p.getString("link")).put("items", items)
            .put("hidden", all.length() - items.length()).put("testing", p.optLong("tested") == 0);
    }

    private static Set<String> dead(JSONObject p) throws JSONException {
        Set<String> s = new HashSet<>();
        JSONArray a = p.optJSONArray("dead");
        for (int i = 0; a != null && i < a.length(); i++) s.add(a.getString(i));
        return s;
    }

    private static boolean due(long then, long now, long gap) { return Math.abs(now - then) >= gap; } // the TV's clock can start out wrong

    /** Once a day, fetches each playlist again and tries its channels. */
    static void runForever(Platform os, Tv tv) throws InterruptedException {
        Map<String, Long> tried = new HashMap<>();
        while (true) {
            try {
                JSONArray l = all(os.dir());
                for (int i = 0; i < l.length(); i++) {
                    String link = l.getJSONObject(i).getString("link");
                    JSONObject p = l.getJSONObject(i);
                    long now = System.currentTimeMillis();
                    if (due(p.optLong("at"), now, day) && (!tried.containsKey(link) || due(tried.get(link), now, day / 24))) {
                        tried.put(link, now);
                        try {
                            if (refresh(os.dir(), p, now)) tv.guideChanged();
                        } catch (IOException e) { // keep what there is
                            os.log("playlist " + p.optString("name"), e);
                        }
                    }
                    p = get(os.dir(), link);
                    if (p != null && (p.optLong("tested") == 0 || due(p.optLong("tested"), now, day)) && test(os, tv, p)) tv.guideChanged();
                }
            } catch (IOException | JSONException | RuntimeException e) {
                os.log("playlists", e);
            }
            synchronized (bell) { bell.wait(nap); }
        }
    }

    /** True if its channels changed. */
    private static boolean refresh(File dir, JSONObject old, long now) throws IOException, JSONException {
        String link = old.getString("link");
        JSONObject p = parse(fetch(link), link);
        if (p.getJSONArray("items").length() == 0) return false;
        p.put("at", now).put("tested", old.optLong("tested"));
        if (old.has("dead")) p.put("dead", old.getJSONArray("dead"));
        return keep(dir, link, p, false) && !p.getJSONArray("items").toString().equals(old.getJSONArray("items").toString());
    }

    /** Tries every channel in it twice. Learns nothing while the internet itself is down. */
    private static boolean test(final Platform os, final Tv tv, JSONObject p) throws IOException, JSONException, InterruptedException {
        final String link = p.getString("link");
        if (!Checker.online(os)) return false;
        JSONArray l = p.getJSONArray("items");
        List<JSONObject> left = new ArrayList<>();
        for (int i = 0; i < l.length(); i++) left.add(l.getJSONObject(i));
        for (int round = 0; round < 2 && !left.isEmpty(); round++) {
            if (round > 0) Thread.sleep(Checker.pause);
            final Set<String> bad = ConcurrentHashMap.newKeySet();
            ExecutorService crew = Executors.newFixedThreadPool(6);
            for (final JSONObject c : left) crew.execute(new Runnable() {
                public void run() {
                    try {
                        tv.yield();
                        if (get(os.dir(), link) != null && !Checker.plays(c)) bad.add(c.optString("id"));
                    } catch (JSONException | InterruptedException e) {
                        bad.add(c.optString("id"));
                    }
                }
            });
            crew.shutdown();
            crew.awaitTermination(3, TimeUnit.HOURS);
            List<JSONObject> still = new ArrayList<>();
            for (JSONObject c : left) if (bad.contains(c.optString("id"))) still.add(c);
            left = still;
        }
        if (!Checker.online(os)) return false;
        JSONArray dead = new JSONArray();
        for (JSONObject c : left) dead.put(c.getString("id"));
        JSONObject now = new JSONObject().put("name", p.get("name")).put("link", link).put("items", l).put("at", p.optLong("at")).put("guide", p.optJSONArray("guide"))
            .put("dead", dead).put("tested", System.currentTimeMillis());
        synchronized (Playlists.class) { // unless it was added afresh in the meantime
            if (get(os.dir(), link) != p) return false;
            keep(os.dir(), link, now, false);
        }
        os.log(p.get("name") + ": " + dead.length() + " of " + l.length() + " don't play here", null);
        return true;
    }

    static JSONObject parse(String text, String link) throws JSONException {
        JSONArray items = new JSONArray();
        Set<String> seen = new HashSet<>();
        String name = "", logo = "", group = "", ua = "", tvg = "";
        int logins = 0;
        JSONArray guide = new JSONArray();
        if (text.contains("#EXT-X-STREAM-INF") || text.contains("#EXT-X-TARGETDURATION")) // the link is a channel itself
            text = "#EXTINF:-1," + title(link) + "\n" + link;
        for (String l : text.split("\r?\n")) {
            l = l.trim();
            if (l.startsWith("#EXTM3U")) {
                Matcher m = ATTR.matcher(l);
                while (m.find()) if (m.group(1).equalsIgnoreCase("url-tvg") || m.group(1).equalsIgnoreCase("x-tvg-url"))
                    for (String g : m.group(2).split(",")) if (guide.length() < 3 && LINK.matcher(g.trim()).matches() && !login(g.trim())) guide.put(g.trim());
            } else if (l.startsWith("#EXTINF")) {
                Map<String, String> a = new LinkedHashMap<>();
                Matcher m = ATTR.matcher(l);
                int end = 0;
                while (m.find()) {
                    a.put(m.group(1).toLowerCase(java.util.Locale.ROOT), m.group(2));
                    end = m.end();
                }
                int comma = l.indexOf(',', end);
                name = comma < 0 ? "" : l.substring(comma + 1).trim();
                if (name.isEmpty()) name = a.containsKey("tvg-name") ? a.get("tvg-name") : "";
                logo = a.containsKey("tvg-logo") ? a.get("tvg-logo") : "";
                group = a.containsKey("group-title") ? a.get("group-title") : "";
                tvg = a.containsKey("tvg-id") ? a.get("tvg-id") : "";
                ua = "";
            } else if (l.toLowerCase(java.util.Locale.ROOT).startsWith("#extvlcopt:http-user-agent=")) {
                ua = l.substring(l.indexOf('=') + 1);
            } else if (l.startsWith("#EXTGRP:")) {
                group = l.substring(8).trim();
            } else if (!l.isEmpty() && !l.startsWith("#")) {
                if (!name.isEmpty() && LINK.matcher(l).matches() && items.length() < MOST) {
                    if (login(l)) logins++;
                    else if (seen.add(l)) {
                        JSONObject c = new JSONObject().put("id", "p" + Integer.toHexString(link.hashCode()) + Integer.toHexString(l.hashCode())).put("name", cut(name, 80)).put("url", l);
                        if (logo.startsWith("https://")) c.put("logo", cut(logo, 500));
                        if (!group.isEmpty()) c.put("note", cut(group.split(";")[0], 24));
                        if (!ua.isEmpty()) c.put("ua", cut(ua, 300));
                        if (!tvg.isEmpty()) c.put("tvg", cut(tvg, 100));
                        items.put(c);
                    }
                }
                name = "";
            }
        }
        return new JSONObject().put("name", title(link)).put("link", link).put("items", items).put("logins", logins).put("guide", guide);
    }

    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n) : s; }

    /** A short name from the file: ".../countries/nz.m3u" is "nz". */
    static String title(String link) {
        String p = link.split("[?#]")[0].replaceAll("/+$", "");
        String f = p.substring(p.lastIndexOf('/') + 1).replaceAll("(?i)\\.m3u8?$", "").replaceAll("[_-]+", " ").trim();
        if (f.isEmpty() || p.indexOf('/', 8) < 0) f = p.replaceAll("^https?://", "").split("[/:]")[0];
        f = cut(f, 28);
        return f.length() <= 3 ? f.toUpperCase(java.util.Locale.ROOT) : Character.toUpperCase(f.charAt(0)) + f.substring(1);
    }

    private static String fetch(String link) throws IOException {
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "TVRemote (home use)");
            try {
                int code = c.getResponseCode();
                if (code / 100 == 3 && c.getHeaderField("Location") != null) {
                    link = new URL(new URL(link), c.getHeaderField("Location")).toString();
                    if (!link.startsWith("http") || login(link)) throw new IOException("led to a login");
                    continue;
                }
                if (code != 200) throw new IOException("answered " + code);
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    byte[] b = new byte[16384];
                    for (int n; (n = in.read(b)) > 0 && o.size() < 6 << 20; ) o.write(b, 0, n);
                    return new String(o.toByteArray(), StandardCharsets.UTF_8);
                }
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }
}
