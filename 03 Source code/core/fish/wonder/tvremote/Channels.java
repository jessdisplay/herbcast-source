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
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The free channels. Each one plays from its broadcaster's own open stream, or from its official YouTube channel. */
final class Channels {
    static String site = "https://www.youtube.com/channel/", page = "https://www.youtube.com/watch?v=";
    private static final Map<String, Object[]> LATELY = new ConcurrentHashMap<>();
    private static final Pattern CANON = Pattern.compile("rel=\"canonical\" href=\"https://www\\.youtube\\.com/watch\\?v=([\\w-]{11})\"");
    private static final Pattern BARRED = Pattern.compile("\"playabilityStatus\":\\{\"status\":\"(UNPLAYABLE|ERROR)\""); // such as not in this country
    private static final Pattern TITLE = Pattern.compile("<meta name=\"title\" content=\"([^\"]*)\"");
    private static final Pattern LISTED = Pattern.compile("\"title\":\\{(?:\"content\":|\"runs\":\\[\\{\"text\":)\"((?:[^\"\\\\]|\\\\.){1,300})\"");
    private static final Pattern VIDEO = Pattern.compile("\"(?:videoId|contentId)\":\"([\\w-]{11})\"");

    private Channels() { }

    /** Favourites, then Sport + Wildlife, then the built-in groups, then the household's own playlists. */
    static JSONArray groups(byte[] list, File dir) throws JSONException {
        JSONArray all = new JSONArray(new String(list, StandardCharsets.UTF_8)), mine = Playlists.all(dir), groups = new JSONArray();
        Set<String> off = Checker.off(dir);
        for (int g = 0; g < all.length(); g++) {
            JSONArray l = all.getJSONObject(g).getJSONArray("items"), keep = new JSONArray();
            for (int i = 0; i < l.length(); i++) {
                JSONObject c = l.getJSONObject(i), on = fresh(dir).optJSONObject(c.getString("id"));
                if (off.contains(c.getString("id"))) continue;
                if (on != null && c.has("top")) c.put("shot", on.optString("id")).put("title", on.optString("title")).put("live", on.optBoolean("live"));
                keep.put(c);
            }
            if (keep.length() > 0) groups.put(all.getJSONObject(g).put("items", keep));
        }
        for (int i = 0; i < mine.length(); i++) groups.put(Playlists.shown(mine.getJSONObject(i)));
        try {
            JSONArray provider = XtreamStore.groups(dir);
            for (int i = 0; i < provider.length(); i++) groups.put(provider.getJSONObject(i));
        } catch (IOException e) {
            // Keep built-in and free-playlist channels available if provider storage cannot be opened.
        }
        JSONArray liked = favs(dir), fav = new JSONArray(), out = new JSONArray();
        for (int f = 0; f < liked.length(); f++) for (int g = 0; g < groups.length(); g++) {
            JSONArray l = groups.getJSONObject(g).getJSONArray("items");
            for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).getString("id").equals(liked.getString(f))) fav.put(l.getJSONObject(i));
        }
        if (fav.length() > 0) out.put(new JSONObject().put("name", FAVS).put("fav", true).put("items", fav));
        JSONObject sport = mine.length() == 0 ? null : SportWildlife.group(dir); // it is picked out of the playlists, so without one there is nothing to show
        if (sport != null && sport.getJSONArray("items").length() > 0) out.put(sport);
        for (int g = 0; g < groups.length(); g++) out.put(groups.get(g));
        return out;
    }

    /** What the pages get. A playlist channel says only that it has a stream: the TV looks the link up itself. */
    static JSONArray pageGroups(byte[] list, File dir) throws JSONException {
        Set<String> theirs = new HashSet<>();
        JSONArray mine = Playlists.all(dir), out = new JSONArray(groups(list, dir).toString());
        JSONArray picks = topPicks(out);
        if (picks.length() > 0) {
            JSONArray arranged = new JSONArray();
            int start = out.length() > 0 && out.getJSONObject(0).optBoolean("fav") ? 1 : 0;
            if (start == 1) arranged.put(out.getJSONObject(0));
            arranged.put(new JSONObject().put("name", "Top Picks").put("items", picks));
            for (int g = start; g < out.length(); g++) arranged.put(out.getJSONObject(g));
            out = arranged;
        }
        for (int p = 0; p < mine.length(); p++) {
            JSONArray l = mine.getJSONObject(p).getJSONArray("items");
            for (int i = 0; i < l.length(); i++) theirs.add(l.getJSONObject(i).getString("id"));
        }
        for (int g = 0; g < out.length(); g++) {
            JSONArray l = out.getJSONObject(g).getJSONArray("items");
            for (int i = 0; i < l.length(); i++) {
                JSONObject channel = l.getJSONObject(i);
                String id = channel.getString("id");
                if (theirs.contains(id)) channel.put("url", "playlist");
                else if (id.startsWith("x") && channel.has("url")) channel.put("url", "provider");
            }
        }
        return out;
    }

    /** Curates a short premium-TV shortlist from provider channel names, preferring HD/4K duplicates. */
    private static JSONArray topPicks(JSONArray groups) throws JSONException {
        Map<String, JSONObject> best = new java.util.HashMap<>();
        for (int g = 0; g < groups.length(); g++) {
            JSONArray items = groups.getJSONObject(g).getJSONArray("items");
            for (int i = 0; i < items.length(); i++) {
                JSONObject channel = items.getJSONObject(i);
                if (!channel.optString("id").startsWith("x")) continue;
                String name = channel.optString("name");
                int rank = pickRank(name);
                if (rank == 0) continue;
                String key = pickKey(name);
                JSONObject previous = best.get(key);
                if (previous == null || quality(name) > quality(previous.optString("name")))
                    best.put(key, channel);
            }
        }
        List<JSONObject> sorted = new ArrayList<>(best.values());
        Collections.sort(sorted, (a, b) -> {
            int score = Integer.compare(pickRank(b.optString("name")), pickRank(a.optString("name")));
            if (score != 0) return score;
            score = Integer.compare(quality(b.optString("name")), quality(a.optString("name")));
            return score != 0 ? score : a.optString("name").compareToIgnoreCase(b.optString("name"));
        });
        JSONArray out = new JSONArray();
        for (int i = 0; i < sorted.size() && i < 30; i++)
            out.put(new JSONObject(sorted.get(i).toString()));
        return out;
    }

    private static int pickRank(String raw) {
        String n = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9+]+", " ").trim();
        if (n.contains("FOX SPORTS")) return 140;
        if (n.contains("SHOWTIME")) return 140;
        if (n.matches(".*\\bESPN\\b.*")) return 132;
        if (n.matches(".*\\bHBO\\b.*")) return 132;
        if (n.contains("BEIN SPORTS")) return 128;
        if (n.contains("SKY SPORTS")) return 124;
        if (n.contains("CINEMAX")) return 122;
        if (n.contains("STARZ")) return 118;
        if (n.contains("TNT SPORTS")) return 116;
        if (n.contains("DAZN")) return 112;
        if (n.matches(".*\\bMGM\\b.*")) return 110;
        if (n.contains("SKY CINEMA")) return 108;
        if (n.contains("PARAMOUNT")) return 104;
        if (n.contains("EUROSPORT")) return 102;
        if (n.matches(".*\\bUFC\\b.*")) return 98;
        if (n.matches(".*\\b(NBA|NFL|MLB|NHL)\\b.*")) return 94;
        if (n.contains("FORMULA 1") || n.matches(".*\\bF1\\b.*") || n.contains("MOTOGP")) return 92;
        if (n.matches(".*\\bAMC\\b.*")) return 86;
        if (n.matches(".*\\bTCM\\b.*")) return 82;
        return 0;
    }

    private static String pickKey(String raw) {
        return raw.toUpperCase(Locale.ROOT)
            .replaceAll("\\b(UHD|FHD|HD|SD|4K|8K|HEVC|H265|H264|1080P|720P|2160P|50FPS|60FPS)\\b", " ")
            .replaceAll("[^A-Z0-9]+", " ").trim();
    }

    private static int quality(String raw) {
        String n = raw.toUpperCase(Locale.ROOT);
        if (n.contains("4K") || n.contains("UHD") || n.contains("2160P")) return 4;
        if (n.contains("FHD") || n.contains("1080P")) return 3;
        if (n.matches(".*\\bHD\\b.*") || n.contains("720P")) return 2;
        if (n.matches(".*\\bSD\\b.*")) return 1;
        return 0;
    }

    static final String FAVS = "Favourites";

    /** The channels someone here has marked, the newest last. */
    static synchronized JSONArray favs(File dir) {
        try {
            return new JSONArray(new String(java.nio.file.Files.readAllBytes(new File(dir, "favourites.json").toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new JSONArray();
        }
    }

    /** Marks a channel, or takes the mark away. */
    static synchronized void fav(File dir, String id) throws IOException {
        JSONArray old = favs(dir), out = new JSONArray();
        for (int i = 0; i < old.length(); i++) if (!old.optString(i).equals(id)) out.put(old.optString(i));
        if (out.length() == old.length() && out.length() < 60) out.put(id);
        File t = new File(dir, "favourites.tmp");
        java.nio.file.Files.write(t.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
        if (!t.renameTo(new File(dir, "favourites.json"))) throw new IOException("could not save");
    }

    /** Every built-in channel, playing here or not. */
    static List<JSONObject> built(byte[] list) throws JSONException {
        List<JSONObject> out = new ArrayList<>();
        JSONArray groups = new JSONArray(new String(list, StandardCharsets.UTF_8));
        for (int g = 0; g < groups.length(); g++) {
            JSONArray l = groups.getJSONObject(g).getJSONArray("items");
            for (int i = 0; i < l.length(); i++) out.add(l.getJSONObject(i));
        }
        return out;
    }

    static List<JSONObject> all(byte[] list, File dir) throws JSONException {
        List<JSONObject> out = new ArrayList<>();
        JSONArray groups = groups(list, dir);
        for (int g = 0; g < groups.length(); g++) {
            if (groups.getJSONObject(g).optBoolean("smart")) continue; // copies without a stream link: the playlist's own entry is the one that plays
            JSONArray l = groups.getJSONObject(g).getJSONArray("items");
            for (int i = 0; i < l.length(); i++) out.add(l.getJSONObject(i));
        }
        return out;
    }

    static JSONObject find(byte[] list, File dir, String id) throws JSONException {
        for (JSONObject c : all(list, dir)) if (c.getString("id").equals(id)) return c;
        return null;
    }

    /** The YouTube link to play: what is on air now, or else the newest video that plays here, followed by the rest. Empty if there is neither. */
    static String link(JSONObject c) throws IOException {
        String yt = c.optString("yt");
        Object[] last = LATELY.get(yt);
        if (last != null && System.nanoTime() - (Long) last[1] < 600_000_000_000L) return (String) last[0];
        String[] on = on(c);
        if (on == null) return "";
        String link = watch(on[0]) + (on[2].isEmpty() ? "&list=UULF" + yt.substring(2) : ""); // that list holds the channel's full-length videos
        LATELY.put(yt, new Object[] {link, System.nanoTime()});
        return link;
    }

    /** What the channel would play: its id, its title, and "live" if it is on air. Null if there is nothing. */
    static String[] on(JSONObject c) throws IOException {
        String yt = c.optString("yt");
        if (!yt.matches("UC[\\w-]{22}")) return null;
        if (!c.has("videos")) {
            String p = get(site + yt + "/live");
            String id = live(p);
            if (!id.isEmpty()) return new String[] {id, title(p), "live"};
        }
        for (Map.Entry<String, String> v : newest(yt).entrySet()) {
            String id = v.getKey(), p = "";
            try {
                p = get(page + id);
            } catch (IOException e) {
                // no way to tell if it plays, so let the TV try
            }
            String t = title(p);
            if (!BARRED.matcher(p).find()) return new String[] {id, t.isEmpty() ? v.getValue() : t, ""}; // barred: for paying members, or not in this country
        }
        return null;
    }

    private static String title(String page) {
        Matcher m = TITLE.matcher(page);
        return !m.find() ? "" : m.group(1).replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    /** What is on the featured channels, by channel. Looked up a few times a day. */
    private static volatile JSONObject fresh;

    static synchronized JSONObject fresh(File dir) {
        if (fresh == null) try {
            fresh = new JSONObject(new String(Files.readAllBytes(new File(dir, "fresh.json").toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            fresh = new JSONObject();
        }
        return fresh;
    }

    static synchronized void fresh(File dir, JSONObject now) throws IOException {
        Files.write(new File(dir, "fresh.json").toPath(), now.toString().getBytes(StandardCharsets.UTF_8));
        fresh = now;
    }

    private static String watch(String id) { return "https://www.youtube.com/watch?v=" + id; }

    /** Whether the channel has anything to play, asking YouTube for as little as possible. */
    static boolean there(JSONObject c) throws IOException {
        String yt = c.optString("yt");
        return !newest(yt).isEmpty() || !c.has("videos") && !live(get(site + yt + "/live")).isEmpty();
    }

    private static String live(String p) {
        Matcher m = CANON.matcher(p);
        return m.find() && p.contains("\"isLiveNow\":true") && !BARRED.matcher(p).find() ? m.group(1) : "";
    }

    /** The newest few videos, each with its title. */
    private static Map<String, String> newest(String yt) throws IOException {
        String p = get(site + yt + "/videos");
        Map<String, String> ids = new java.util.LinkedHashMap<>();
        int at = p.indexOf("richItemRenderer");
        Matcher m = VIDEO.matcher(p);
        if (at >= 0) for (boolean more = m.find(at); more && ids.size() < 4; more = m.find()) if (!ids.containsKey(m.group(1))) {
            int pic = p.indexOf("/vi/" + m.group(1) + "/", at); // its picture comes first, then its title
            Matcher t = LISTED.matcher(p);
            String name = "";
            if (pic >= 0 && t.find(pic)) try {
                name = new JSONObject("{\"t\":\"" + t.group(1) + "\"}").getString("t");
            } catch (JSONException e) {
                // a picture without a title will do
            }
            ids.put(m.group(1), name);
        }
        return ids;
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36");
        c.setRequestProperty("Accept-Language", "en");
        c.setRequestProperty("Cookie", "SOCS=CAI"); // declines YouTube's optional cookies
        if (c.getResponseCode() == 429) {
            c.disconnect();
            throw new Checker.Busy();
        }
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0 && o.size() < 4 << 20; ) o.write(b, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }
}
