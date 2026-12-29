package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Tries every built-in channel from this home's own internet, so that ones that don't play here are never offered. */
final class Checker {
    static long every = 6 * 3_600_000L, soon = 3 * 60_000L, pause = 45_000L, calm = 5000L;
    private static final Set<String> off = new HashSet<>();
    private static boolean read, done;

    private Checker() { }

    /** The channels to leave out, or null until the first check of this TV's connection has finished. */
    static synchronized Set<String> off(File dir) {
        if (!read) {
            read = true;
            try {
                JSONArray a = new JSONArray(new String(Files.readAllBytes(new File(dir, "off.json").toPath()), StandardCharsets.UTF_8));
                for (int i = 0; i < a.length(); i++) off.add(a.getString(i));
                done = true;
            } catch (IOException | JSONException e) {
                // not checked yet
            }
        }
        return new HashSet<>(off);
    }

    static synchronized boolean done() { return done; }

    /** Takes the new word on these channels, and leaves the others as they were. */
    private static synchronized boolean set(File dir, Set<String> asked, Set<String> bad) throws IOException {
        Set<String> now = new HashSet<>(off);
        now.removeAll(asked);
        now.addAll(bad);
        if (done && now.equals(off)) return false;
        off.clear();
        off.addAll(now);
        done = true;
        Files.write(new File(dir, "off.json").toPath(), new JSONArray(now).toString().getBytes(StandardCharsets.UTF_8));
        return true;
    }

    static void runForever(Platform os, Tv tv) throws InterruptedException {
        off(os.dir());
        for (int fails = 0; ; ) {
            boolean ok = false;
            try {
                ok = streams(os, tv);
            } catch (IOException | JSONException e) {
                os.log("checker", e);
            }
            fails = ok ? 0 : Math.min(fails + 1, 8);
            Thread.sleep(ok ? every : Math.min(every, soon << fails - 1));
        }
    }

    /** YouTube shuts out a home that asks too much of it, so this goes once a day, and slowly. */
    static void youtubeForever(Platform os, Tv tv) throws InterruptedException {
        File last = new File(os.dir(), "youtube.txt"), best = new File(os.dir(), "fresh.json");
        Thread.sleep(calm * 4);
        while (true) {
            if (Math.abs(System.currentTimeMillis() - best.lastModified()) > every) try {
                featured(os, tv);
            } catch (IOException | JSONException e) {
                os.log("featured", e);
            }
            if (Math.abs(System.currentTimeMillis() - last.lastModified()) > every * 4) try {
                if (done() && youtube(os, tv)) Files.write(last.toPath(), new byte[] {'1'});
            } catch (IOException | JSONException e) {
                os.log("checker", e);
            }
            Thread.sleep(done() ? every / 3 : calm * 12);
        }
    }

    /** Whether the internet works: one of the channels known to play here does. */
    static boolean online(Platform os) throws IOException, JSONException {
        Set<String> off = off(os.dir());
        int tries = 0;
        for (JSONObject c : Channels.built(os.asset("channels.json"))) if (c.has("url") && !off.contains(c.getString("id")) && tries++ < 5 && plays(c)) return true;
        return false;
    }

    private static Map<String, JSONObject> built(Platform os, boolean direct) throws IOException, JSONException {
        Map<String, JSONObject> m = new HashMap<>();
        for (JSONObject c : Channels.built(os.asset("channels.json"))) if (c.has("url") == direct) m.put(c.getString("id"), c);
        return m;
    }

    /** False when most of them failed, which says more about the connection than about the channels. Then nothing changes. */
    private static boolean settle(Platform os, Tv tv, Set<String> asked, Set<String> bad) throws IOException {
        if (bad.size() * 2 > asked.size()) return false;
        if (set(os.dir(), asked, bad)) tv.guideChanged();
        os.log("don't play here: " + bad, null);
        return true;
    }

    static boolean streams(Platform os, Tv tv) throws IOException, JSONException, InterruptedException {
        Map<String, JSONObject> all = built(os, true), left = new HashMap<>(all);
        for (int round = 0; round < 3 && !left.isEmpty(); round++) { // one hiccup is no reason to drop a channel
            if (round > 0) Thread.sleep(pause);
            for (JSONObject c : left.values().toArray(new JSONObject[0])) {
                tv.yield();
                if (plays(c)) left.remove(c.getString("id"));
            }
        }
        return settle(os, tv, all.keySet(), new HashSet<>(left.keySet()));
    }

    /** Sees what is on the featured channels, for their pictures and titles. */
    static void featured(Platform os, Tv tv) throws IOException, JSONException, InterruptedException {
        JSONObject old = Channels.fresh(os.dir()), now = new JSONObject();
        for (JSONObject c : built(os, false).values()) {
            if (!c.has("top")) continue;
            String id = c.getString("id");
            Thread.sleep(calm / 2);
            tv.yield();
            try {
                String[] on = Channels.on(c);
                if (on != null) now.put(id, new JSONObject().put("id", on[0]).put("title", on[1]).put("live", !on[2].isEmpty()));
            } catch (IOException e) { // keep the last picture
                if (old.has(id)) now.put(id, old.getJSONObject(id));
                if (e instanceof Busy) os.log("YouTube asked to slow down", null);
            }
        }
        if (now.length() == 0) throw new IOException("YouTube gave nothing");
        boolean news = !now.toString().equals(old.toString());
        Channels.fresh(os.dir(), now);
        if (news) tv.guideChanged();
    }

    static boolean youtube(Platform os, Tv tv) throws IOException, JSONException, InterruptedException {
        Map<String, JSONObject> all = built(os, false), left = new HashMap<>(all);
        for (int round = 0; round < 2; round++) for (JSONObject c : left.values().toArray(new JSONObject[0])) {
            Thread.sleep(calm);
            tv.yield();
            try {
                if (Channels.there(c)) left.remove(c.getString("id"));
            } catch (Busy e) {
                return false;
            } catch (IOException e) {
                os.log(c.getString("id"), e);
            }
        }
        return settle(os, tv, all.keySet(), new HashSet<>(left.keySet()));
    }

    /** Follows a stream down to a piece of real video, the way a player does. */
    static boolean plays(JSONObject c) {
        try {
            String[] at = {c.getString("url")};
            for (int depth = 0; depth < 4; depth++) {
                byte[] b = fetch(at, c.optString("ua"));
                String list = new String(b, StandardCharsets.UTF_8).replaceAll("^[\\s\uFEFF]+", "");
                if (!list.startsWith("#EXTM3U")) return b.length >= 1024 && !list.startsWith("<") && !list.startsWith("{"); // video, and not a page that says no
                if (list.contains("com.apple.streamingkeydelivery") || list.contains("urn:uuid:edef8ba9")) return false; // locked to one player
                boolean more = list.contains("#EXT-X-STREAM-INF");
                String next = "";
                for (String l : list.split("\r?\n")) {
                    if (l.trim().isEmpty() || l.startsWith("#")) continue;
                    next = l.trim();
                    if (more) break; // the first quality, or else the newest piece
                }
                if (next.isEmpty()) return false;
                at[0] = new URL(new URL(at[0]), next).toString();
            }
        } catch (Busy e) {
            return true; // asked to slow down, which is not a no
        } catch (IOException | JSONException | RuntimeException e) {
            return false;
        }
        return false;
    }

    static final class Busy extends IOException { }

    /** All of a list, or just the start of anything else, which may never end. */
    private static byte[] fetch(String[] at, String ua) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(at[0]).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(10000);
        h.setInstanceFollowRedirects(true);
        if (!ua.isEmpty()) h.setRequestProperty("User-Agent", ua);
        try {
            if (h.getResponseCode() == 429) throw new Busy();
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[1024];
                int most = 1024;
                for (int n; o.size() < most && (n = in.read(b)) > 0; ) {
                    o.write(b, 0, n);
                    if (most == 1024 && o.size() >= 16) most = new String(o.toByteArray(), 0, 16, StandardCharsets.UTF_8).contains("#EXTM3U") ? 2 << 20 : 1025;
                }
                at[0] = h.getURL().toString();
                return o.toByteArray();
            }
        } finally {
            h.disconnect();
        }
    }
}
