package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What to watch: show details and artwork from TVmaze (tvmaze.com, CC BY-SA 4.0). */
final class Feed {
    static String api = "https://api.tvmaze.com", art = "https://static.tvmaze.com/";
    static long pause = 650; // TVmaze allows 20 calls every 10 seconds
    private static final long FRESH = 12 * 3600_000L;
    private static final int DAYS = 9;

    /** Service names on TVmaze, and the start of the matching TV app's id. */
    private static final String[][] SERVICES = {
        {"Netflix", "com.netflix"}, {"Disney+", "com.disney.disneyplus"}, {"Prime Video", "com.amazon.amazonvideo"},
        {"Apple TV", "com.apple.atve"}, {"Apple TV+", "com.apple.atve"}, {"HBO Max", "com.wbd.stream"}, {"Max", "com.wbd.stream"},
        {"HBO", "com.wbd.stream"}, {"Paramount+", "com.cbs"}, {"Stan", "au.com.stan"}, {"Stan.", "au.com.stan"},
        {"BINGE", "au.com.streamotion.ares"}, {"ABC iview", "au.net.abc.iview"}, {"iview", "au.net.abc.iview"},
        {"SBS On Demand", "com.sbs.ondemand"}, {"SBS on Demand", "com.sbs.ondemand"}, {"9Now", "au.com.mi9"}, {"7plus", "com.swm"},
        {"Crunchyroll", "com.crunchyroll"}, {"10 Play", "au.com.ten"}, {"10play", "au.com.ten"},
        // Free-to-air channels, for Australian shows only: see trim.
        {"ABC", "au.net.abc.iview"}, {"ABC TV", "au.net.abc.iview"}, {"SBS", "com.sbs.ondemand"}, {"Seven Network", "com.swm"},
        {"Nine Network", "au.com.mi9"}, {"Network 10", "au.com.ten"}};

    /**
     * Shows worth recommending any week, each with the service that has it here. Several shows can share a name,
     * so one only counts when its service matches too. "!" marks a show that TVmaze lists under a foreign service:
     * its first year is matched instead.
     */
    private static final String[][] BEST = {
        {"Adolescence", "com.netflix"},
        {"Severance", "com.apple.atve"},
        {"Andor", "com.disney.disneyplus"},
        {"!2024 Shōgun", "com.disney.disneyplus"},
        {"Slow Horses", "com.apple.atve"},
        {"!2022 The Bear", "com.disney.disneyplus"},
        {"Fallout", "com.amazon.amazonvideo"},
        {"Chernobyl", "com.wbd.stream"},
        {"Arcane", "com.netflix"},
        {"Succession", "com.wbd.stream"},
        {"Colin From Accounts", "au.com.streamotion.ares"},
        {"Fisk", "au.net.abc.iview"},
        {"The White Lotus", "com.wbd.stream"},
        {"Black Mirror", "com.netflix"},
        {"Clarkson's Farm", "com.amazon.amazonvideo"},
        {"Silo", "com.apple.atve"},
        {"The Last of Us", "com.wbd.stream"},
        {"Beef", "com.netflix"},
        {"Deadloch", "com.amazon.amazonvideo"},
        {"The Crown", "com.netflix"},
        {"Pluribus", "com.apple.atve"},
        {"Bluey", "au.net.abc.iview"},
        {"The Penguin", "com.wbd.stream"},
        {"Ripley", "com.netflix"},
        {"Invincible", "com.amazon.amazonvideo"},
        {"Shrinking", "com.apple.atve"},
        {"Boy Swallows Universe", "com.netflix"},
        {"!2022 The Tourist", "au.com.stan"},
        {"Reacher", "com.amazon.amazonvideo"},
        {"Blue Eye Samurai", "com.netflix"},
        {"The Studio", "com.apple.atve"},
        {"The Pitt", "com.wbd.stream"},
        {"Stranger Things", "com.netflix"},
        {"The Mandalorian", "com.disney.disneyplus"},
        {"MobLand", "com.cbs"},
        {"The Boys", "com.amazon.amazonvideo"},
        {"Ted Lasso", "com.apple.atve"},
        {"Dark", "com.netflix"},
        {"Hacks", "com.wbd.stream"},
        {"Bump", "au.com.stan"},
        {"Rivals", "com.disney.disneyplus"},
        {"Landman", "com.cbs"},
        {"The Queen's Gambit", "com.netflix"},
        {"Mindhunter", "com.netflix"},
        {"The Wire", "com.wbd.stream"},
        {"Pachinko", "com.apple.atve"},
        {"Alone Australia", "com.sbs.ondemand"},
        {"!2021 Only Murders in the Building", "com.disney.disneyplus"},
        {"Squid Game", "com.netflix"},
        {"The Diplomat", "com.netflix"},
        {"Bad Sisters", "com.apple.atve"},
        {"The Sopranos", "com.wbd.stream"},
        {"Loki", "com.disney.disneyplus"},
        {"Black Snow", "au.com.stan"},
        {"Wednesday", "com.netflix"},
        {"Heartbreak High", "com.netflix"},
        {"For All Mankind", "com.apple.atve"},
        {"Baby Reindeer", "com.netflix"},
        {"Tulsa King", "com.cbs"},
        {"House of the Dragon", "com.wbd.stream"},
        {"Dark Matter", "com.apple.atve"},
        // Disney, Marvel and Star Wars
        {"X-Men '97", "com.disney.disneyplus"}, {"What If...?", "com.disney.disneyplus"}, {"Ahsoka", "com.disney.disneyplus"},
        {"WandaVision", "com.disney.disneyplus"}, {"Percy Jackson and the Olympians", "com.disney.disneyplus"}, {"Agatha All Along", "com.disney.disneyplus"},
        {"Daredevil: Born Again", "com.disney.disneyplus"}, {"Star Wars: The Clone Wars", "com.disney.disneyplus"}, {"Moon Knight", "com.disney.disneyplus"},
        {"Your Friendly Neighborhood Spider-Man", "com.disney.disneyplus"}, {"!1989 The Simpsons", "com.disney.disneyplus"}, {"!2012 Gravity Falls", "com.disney.disneyplus"},
        {"!2007 Phineas and Ferb", "com.disney.disneyplus"}, {"!1999 Futurama", "com.disney.disneyplus"},
        // Anime
        {"Star Wars: Visions", "com.disney.disneyplus"}, {"!2022 Bleach: Thousand-Year Blood War", "com.disney.disneyplus"},
        {"Cyberpunk: Edgerunners", "com.netflix"}, {"Pluto", "com.netflix"}, {"Devilman Crybaby", "com.netflix"}, {"Beastars", "com.netflix"},
        {"Scott Pilgrim Takes Off", "com.netflix"}, {"!2024 Delicious in Dungeon", "com.netflix"}, {"!2024 Dandadan", "com.netflix"},
        {"!2025 Sakamoto Days", "com.netflix"}, {"!2018 Violet Evergarden", "com.netflix"}, {"!2024 Ranma ½", "com.netflix"},
        {"Castlevania", "com.netflix"}, {"One Piece", "com.netflix"},
        {"!1999 One Piece", "com.netflix"}, {"!2019 Demon Slayer", "com.netflix"}, {"!2006 Death Note", "com.netflix"},
        {"!2011 Hunter x Hunter", "com.netflix"}, {"!1995 Neon Genesis Evangelion", "com.netflix"},
        {"Star Wars: The Bad Batch", "com.disney.disneyplus"}, {"Star Wars: Skeleton Crew", "com.disney.disneyplus"}, {"!2017 DuckTales", "com.disney.disneyplus"},
    };

    private final Platform os;
    private final Runnable changed;
    private final Map<Integer, JSONObject> known = new ConcurrentHashMap<>();
    private final Map<Integer, Object> locks = new ConcurrentHashMap<>();
    private volatile byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
    private volatile int rev;
    private long built;

    Feed(Platform os, Runnable changed) {
        this.os = os;
        this.changed = changed;
        new File(os.dir(), "art").mkdirs();
        try {
            JSONObject o = new JSONObject(new String(read(new FileInputStream(file())), StandardCharsets.UTF_8));
            JSONArray all = o.getJSONArray("shows");
            for (int i = 0; i < all.length(); i++) known.put(all.getJSONObject(i).getInt("id"), all.getJSONObject(i));
            built = o.optInt("app") == os.version() ? o.getLong("built") : 0; // a new version may pick other shows
            body = o.toString().getBytes(StandardCharsets.UTF_8);
            rev = 1;
        } catch (IOException | JSONException e) {
            // first run
        }
    }

    private File file() { return new File(os.dir(), "feed.json"); }

    int rev() { return rev; }

    byte[] body() { return body; }

    void keepFresh() throws InterruptedException {
        while (true) {
            long wait = 3600_000L;
            if (Math.abs(System.currentTimeMillis() - built) > FRESH) {
                try {
                    build();
                } catch (IOException | JSONException | RuntimeException e) {
                    os.log("feed", e);
                    wait = 60_000L;
                }
            }
            Thread.sleep(wait);
        }
    }

    // ---- TVmaze ----

    private static byte[] read(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                o.write(b, 0, n);
                if (o.size() > 24 << 20) throw new IOException("too big");
            }
            return o.toByteArray();
        } finally {
            in.close();
        }
    }

    private static long last;

    private static synchronized void pace() throws InterruptedException {
        long wait = last + pause - System.currentTimeMillis();
        if (wait > 0 && wait <= pause) Thread.sleep(wait);
        last = System.currentTimeMillis();
    }

    private static byte[] get(String url) throws IOException, InterruptedException {
        if (url.startsWith(api)) pace();
        for (int i = 0; ; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "TVRemote/2 (home use)");
            int code = c.getResponseCode();
            if (code == 200) return read(c.getInputStream());
            c.disconnect();
            if (code == 404) return null;
            if (code != 429 || i == 4) throw new IOException("TVmaze said " + code);
            Thread.sleep(5000);
        }
    }

    private static String str(JSONObject o, String k) { return o == null || o.isNull(k) ? "" : o.optString(k); }

    private static String plain(String html) {
        String s = html.replaceAll("<[^>]+>", "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").trim();
        if (s.length() <= 420) return s;
        int cut = s.lastIndexOf(". ", 420);
        return cut > 120 ? s.substring(0, cut + 1) : s.substring(0, s.lastIndexOf(' ', 420)) + "…";
    }

    /** Keeps what the page needs from a TVmaze show. */
    private JSONObject trim(JSONObject s, String service) throws JSONException {
        JSONObject web = s.optJSONObject("webChannel"), net = s.optJSONObject("network");
        String app = service;
        for (JSONObject ch : new JSONObject[] {web, net}) {
            if (app != null || ch == null) continue;
            String name = str(ch, "name"), country = str(ch.optJSONObject("country"), "code");
            if (!country.isEmpty() && !country.equals("AU") && !name.equals("HBO") && !name.equals("HBO Max") && !name.equals("Max")) continue;
            for (String[] v : SERVICES) if (v[0].equalsIgnoreCase(name)) app = v[1];
        }
        String site = str(s, "officialSite"), link = "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("netflix\\.com/(?:[a-z-]+/)?title/(\\d+)").matcher(site);
        if ("com.netflix".equals(app) && m.find()) link = "https://www.netflix.com/title/" + m.group(1) + "?source=30";
        else if ("com.disney.disneyplus".equals(app) && site.startsWith("https://www.disneyplus.com/")) link = site;
        else if ("com.apple.atve".equals(app) && site.startsWith("https://tv.apple.com/")) link = site;
        else if ("au.net.abc.iview".equals(app) && site.startsWith("https://iview.abc.net.au/")) link = site;
        JSONObject r = s.optJSONObject("rating"), i = s.optJSONObject("image");
        String img = str(i, "original").isEmpty() ? str(i, "medium") : str(i, "original");
        JSONArray g = s.optJSONArray("genres"), genres = new JSONArray();
        for (int n = 0; g != null && n < Math.min(2, g.length()); n++) genres.put(g.optString(n));
        String year = str(s, "premiered");
        JSONObject o = new JSONObject();
        if (String.valueOf(g).contains("\"Anime\"")) o.put("anime", true);
        o.put("id", s.getInt("id")).put("name", str(s, "name")).put("year", year.length() > 3 ? year.substring(0, 4) : "");
        o.put("rating", r == null || r.isNull("average") ? 0 : r.optDouble("average", 0)).put("genres", genres);
        o.put("about", plain(str(s, "summary"))).put("service", app == null ? "" : app).put("link", link);
        o.put("weight", s.optInt("weight")).put("kind", str(s, "type")).put("lang", str(s, "language")).put("img", img).put("url", str(s, "url"));
        return o;
    }

    private static boolean wanted(JSONObject o) {
        String k = o.optString("kind"), g = String.valueOf(o.opt("genres"));
        return !o.optString("service").isEmpty() && !o.optString("img").isEmpty() && !g.contains("Adult")
            && (k.equals("Scripted") || k.equals("Animation") || k.equals("Documentary") || k.equals("Reality") || k.equals("Variety"));
    }

    private static double appeal(JSONObject o) {
        double r = o.optDouble("rating", 0);
        return o.optInt("weight") + (r > 0 ? (r - 7) * 8 : 0) + (o.optString("lang").equals("English") ? 14 : 0) - (o.optString("kind").equals("Reality") ? 6 : 0);
    }

    private void build() throws IOException, JSONException, InterruptedException {
        os.log("feed: building", null);
        Map<Integer, JSONObject> fresh = new LinkedHashMap<>();
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        day.setTimeZone(TimeZone.getDefault());
        long now = System.currentTimeMillis();
        List<Integer> best = new ArrayList<>();
        for (int d = 0; d < DAYS; d++) {
            for (String country : new String[] {"", "AU"}) {
                byte[] b = get(api + "/schedule/web?date=" + day.format(new Date(now - d * 86400000L)) + "&country=" + country);
                if (b == null) continue;
                JSONArray eps = new JSONArray(new String(b, StandardCharsets.UTF_8));
                for (int i = 0; i < eps.length(); i++) {
                    JSONObject e = eps.optJSONObject(i), em = e == null ? null : e.optJSONObject("_embedded"), s = em == null ? null : em.optJSONObject("show");
                    if (s == null || fresh.containsKey(s.getInt("id"))) continue;
                    JSONObject o = trim(s, null);
                    if (wanted(o)) fresh.put(o.getInt("id"), o.put("new", true).put("first", e.optInt("season") == 1 && e.optInt("number") == 1));
                }
            }
            if (d == 2 && body.length < 10) publish(fresh, best, now, false); // something to look at while the rest loads
        }
        for (String[] b : BEST) {
            boolean foreign = b[0].startsWith("!");
            String name = foreign ? b[0].substring(6) : b[0], year = foreign ? b[0].substring(1, 5) : "";
            if (!carried(b[1])) continue; // no app for it on this TV
            try {
                JSONObject o = lookUp(name, b[1], year);
                if (o == null || !wanted(o)) {
                    os.log("feed: no match for " + name, null);
                    continue;
                }
                JSONObject had = fresh.get(o.getInt("id"));
                if (had != null) o.put("new", had.optBoolean("new")).put("first", had.optBoolean("first"));
                o.put("bg", background(o.getInt("id")));
                fresh.put(o.getInt("id"), o);
                if (!best.contains(o.getInt("id"))) best.add(o.getInt("id"));
            } catch (IOException e) {
                os.log("feed: " + name, e);
            }
        }
        publish(fresh, best, now, true);
        built = now;
    }

    private static String bare(String s) { return s.toLowerCase(Locale.ROOT).replace('ō', 'o').replaceAll("[^a-z0-9]", ""); }

    private JSONObject lookUp(String name, String service, String year) throws IOException, JSONException, InterruptedException {
        byte[] b = get(api + "/search/shows?q=" + URLEncoder.encode(name, "UTF-8"));
        JSONArray l = b == null ? new JSONArray() : new JSONArray(new String(b, StandardCharsets.UTF_8));
        JSONObject found = null;
        for (int i = 0; i < l.length(); i++) {
            JSONObject s = l.getJSONObject(i).getJSONObject("show"), o = trim(s, year.isEmpty() ? null : service);
            if (!bare(o.optString("name")).equals(bare(name)) || !o.optString("service").equals(service)
                || !year.isEmpty() && !o.optString("year").equals(year)) continue;
            if (found == null || o.optInt("weight") > found.optInt("weight")) found = o;
        }
        return found;
    }

    private static List<JSONObject> sorted(List<JSONObject> l) {
        Collections.sort(l, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) { return Double.compare(appeal(b), appeal(a)); }
        });
        return l;
    }

    private void publish(Map<Integer, JSONObject> all, List<Integer> best, long now, boolean whole) throws JSONException, IOException, InterruptedException {
        List<JSONObject> recent = new ArrayList<>();
        for (JSONObject o : all.values()) if (o.optBoolean("new")) recent.add(o);
        sorted(recent);
        Set<Integer> keep = new LinkedHashSet<>();
        JSONArray news = new JSONArray(), top = new JSONArray(), hero = new JSONArray();
        Map<String, Integer> per = new LinkedHashMap<>();
        for (JSONObject o : recent) { // up to 14 from each service, so that one doesn't crowd out the rest
            int n = per.containsKey(o.optString("service")) ? per.get(o.optString("service")) : 0;
            if (n >= 14) continue;
            per.put(o.optString("service"), n + 1);
            news.put(o.getInt("id"));
            keep.add(o.getInt("id"));
        }
        List<Integer> shuffled = new ArrayList<>(best);
        Collections.shuffle(shuffled, new Random(now / 86400000L)); // a different line-up every day
        for (int id : shuffled) {
            top.put(id);
            keep.add(id);
        }
        // The big pictures: the week's strongest, mixed with all-time favourites, on apps this TV has.
        Set<Integer> lead = new LinkedHashSet<>();
        int a = 0, b = 0;
        while (lead.size() < 7 && (a < recent.size() || b < shuffled.size())) {
            while (a < recent.size() && !(has(recent.get(a)) && recent.get(a).optString("lang").equals("English"))) a++;
            if (a < recent.size()) lead.add(recent.get(a++).getInt("id"));
            while (b < shuffled.size() && !has(all.get(shuffled.get(b)))) b++;
            if (b < shuffled.size() && lead.size() < 7) lead.add(shuffled.get(b++));
        }
        for (int id : lead) {
            JSONObject o = all.get(id);
            if (!o.has("bg")) o.put("bg", background(id));
            hero.put(id);
            keep.add(id);
        }
        JSONArray shows = new JSONArray();
        Map<Integer, JSONObject> next = new LinkedHashMap<>();
        for (int id : keep) {
            JSONObject o = all.get(id);
            JSONObject before = known.get(id);
            if (!o.has("bg") && before != null && before.has("bg")) o.put("bg", before.get("bg"));
            next.put(id, o);
            shows.put(o);
        }
        known.putAll(next);
        JSONObject out = new JSONObject().put("built", whole ? now : 0) /* a restart halfway then starts over */.put("app", os.version()).put("hero", hero).put("new", news).put("best", top).put("shows", shows);
        byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
        File tmp = new File(os.dir(), "feed.tmp");
        try (OutputStream o = new FileOutputStream(tmp)) { o.write(bytes); }
        if (!tmp.renameTo(file())) os.log("feed: could not save", null);
        body = bytes;
        rev++;
        tidy(next.keySet());
        os.log("feed: " + shows.length() + " shows", null);
        changed.run();
    }

    private boolean has(JSONObject o) { return carried(o.optString("service")); }

    private boolean carried(String service) {
        for (Platform.App a : os.apps()) if (a.id.startsWith(service)) return true;
        return false;
    }

    /** A picture's size in bytes, without fetching it. */
    private static long size(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            long n = c.getResponseCode() == 200 ? c.getContentLength() : 0;
            c.disconnect();
            return n;
        } catch (IOException e) {
            return 0;
        }
    }

    /** The wide picture with the most detail. Plain logo cards, which repeat the name, have very little. */
    private String background(int id) throws InterruptedException {
        try {
            byte[] b = get(api + "/shows/" + id + "/images");
            JSONArray l = b == null ? new JSONArray() : new JSONArray(new String(b, StandardCharsets.UTF_8));
            String any = "", rich = "";
            double most = 0;
            int looked = 0;
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.getJSONObject(i), res = o.optJSONObject("resolutions");
                if (!str(o, "type").equals("background") || res == null) continue;
                JSONObject full = res.optJSONObject("original");
                String u = str(full, "url");
                if (any.isEmpty()) any = u;
                if (full == null || full.optInt("width") < 1200 || !u.endsWith(".jpg") || looked++ >= 8) continue;
                double detail = 8.0 * size(u) / Math.max(1, full.optInt("width") * (double) full.optInt("height"));
                if (detail > most) {
                    most = detail;
                    rich = u;
                }
            }
            if (!rich.isEmpty()) return rich;
            return any;
        } catch (IOException | JSONException e) {
            return "";
        }
    }

    byte[] search(String q) throws IOException, JSONException, InterruptedException {
        JSONArray out = new JSONArray();
        byte[] b = q.trim().isEmpty() ? null : get(api + "/search/shows?q=" + URLEncoder.encode(q.trim(), "UTF-8"));
        JSONArray l = b == null ? new JSONArray() : new JSONArray(new String(b, StandardCharsets.UTF_8));
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = trim(l.getJSONObject(i).getJSONObject("show"), null);
            JSONObject before = known.get(o.getInt("id"));
            if (before != null) o = before;
            else known.put(o.getInt("id"), o);
            if (!o.optString("img").isEmpty() && !String.valueOf(o.opt("genres")).contains("Adult")) out.put(o);
        }
        return new JSONObject().put("shows", out).toString().getBytes(StandardCharsets.UTF_8);
    }

    // ---- Artwork, kept on the TV so that it loads fast and TVmaze isn't asked twice ----

    byte[] poster(int id) throws IOException, InterruptedException {
        JSONObject o = known.get(id);
        return o == null ? null : picture("p" + id, o.optString("img"), 420);
    }

    /** The wide picture, looked up the first time someone opens the show. */
    byte[] wide(int id) throws IOException, InterruptedException, JSONException {
        JSONObject o = known.get(id);
        if (o == null) return null;
        String u = o.optString("bg");
        if (!o.has("bg")) o.put("bg", u = background(id));
        return u.isEmpty() ? null : picture("w" + id, u, 1280);
    }

    private byte[] picture(String key, String url, int width) throws IOException, InterruptedException {
        if (!url.startsWith(art)) return null;
        File f = new File(new File(os.dir(), "art"), key + "-" + Integer.toHexString(url.hashCode()) + ".jpg");
        Object lock = new Object(), had = ((ConcurrentHashMap<Integer, Object>) locks).putIfAbsent(f.hashCode(), lock);
        synchronized (had == null ? lock : had) {
            if (f.exists()) return read(new FileInputStream(f));
            byte[] raw = get(url), small = raw == null ? null : os.shrink(raw, width);
            if (small == null) return null;
            File tmp = new File(f.getPath() + ".tmp");
            try (OutputStream o = new FileOutputStream(tmp)) { o.write(small); }
            tmp.renameTo(f);
            return small;
        }
    }

    private void tidy(Set<Integer> keep) {
        File[] l = new File(os.dir(), "art").listFiles();
        if (l == null || l.length < 500) return;
        Set<String> ids = new HashSet<>();
        for (int i : keep) ids.add(String.valueOf(i));
        for (File f : l) {
            String n = f.getName();
            int dash = n.indexOf('-');
            if (dash < 1 || !ids.contains(n.substring(1, dash))) f.delete();
        }
    }
}
