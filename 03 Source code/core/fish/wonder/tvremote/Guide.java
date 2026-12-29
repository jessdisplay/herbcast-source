package fish.wonder.tvremote;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import javax.xml.parsers.SAXParserFactory;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** What is on, now and for the next two days, from free XMLTV guides. */
final class Guide {
    static String shelf = "https://epgshare01.online/epgshare01/epg_ripper_";
    static long every = 12 * 3_600_000L;
    private static final int CHANNELS = 400, EACH = 90;
    private static final long AHEAD = 48 * 3_600_000L;
    /** Our channel, the guide it is in, and its name there. Checked by hand: a wrong guide is worse than none. */
    private static final String[][] BUILT = {
        {"aje", "HK1", "Al.Jazeera.English.hk"}, {"euronews", "HK1", "euronews.hk"}, {"f24", "HK1", "France.24.hk"},
        {"dw", "TR1", "DEUTSCHE.WELLE.(EN).tr"}, {"aja", "TR1", "AL.JAZEERA.ARABIC.tr"}, {"arirang", "TR1", "ARIRANG.tr"}, {"arirangk", "TR1", "ARIRANG.tr"},
        {"trt1", "TR1", "TRT.1.tr"}, {"trthaber", "TR1", "TRT.HABER.tr"}, {"trtmuzik", "TR1", "TRT.M\u00dcZ\u0130K.tr"}, {"trtcocuk", "TR1", "TRT.\u00c7OCUK.tr"},
        {"daserste", "DE1", "Das.Erste.de"}, {"ardalpha", "DE1", "ARD.alpha.de"}, {"br", "DE1", "BR.de"}, {"ndr", "DE1", "NDR.de"}, {"wdr", "DE1", "WDR.de"},
        {"comet", "US2", "Comet.us2"}, {"charge", "US2", "CHARGE!.us2"}, {"nest", "US2", "The.Nest.us2"}, {"rmtv", "US2", "Real.Madrid.us2"}};

    private static JSONObject on; // never changed once made, only replaced
    private static long at;
    private static int rev;

    private Guide() { }

    private static File file(File dir) { return new File(dir, "guide.json"); }

    private static synchronized JSONObject load(File dir) {
        if (on == null) try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(file(dir).toPath()), StandardCharsets.UTF_8));
            on = o.getJSONObject("on");
            at = o.getLong("at");
        } catch (IOException | JSONException e) {
            on = new JSONObject();
        }
        return on;
    }

    static synchronized int rev() { return rev; }

    /** Programmes from now on, by channel: start, end, title, and a line about it. */
    static byte[] shown(File dir, long now) throws JSONException {
        JSONObject all = load(dir), out = new JSONObject();
        long most = all.length() > 80 ? 8 * 3_600_000L : 30 * 3_600_000L;
        for (Iterator<String> i = all.keys(); i.hasNext(); ) {
            String id = i.next();
            JSONArray l = all.getJSONArray(id), keep = new JSONArray();
            for (int n = 0; n < l.length(); n++) {
                JSONArray p = l.getJSONArray(n);
                if (p.getLong(1) > now && p.getLong(0) < now + most) keep.put(p);
            }
            if (keep.length() > 0) out.put(id, keep);
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** The programme on a channel at a moment, or null. */
    static JSONArray at(File dir, String id, long when) throws JSONException {
        JSONArray l = load(dir).optJSONArray(id);
        for (int n = 0; l != null && n < l.length(); n++) if (l.getJSONArray(n).getLong(0) <= when && l.getJSONArray(n).getLong(1) > when) return l.getJSONArray(n);
        return null;
    }

    static void runForever(Platform os, Tv tv) throws InterruptedException {
        String had = "";
        while (true) {
            load(os.dir());
            boolean ok = true;
            long now = System.currentTimeMillis();
            String lists = links(os.dir()).toString();
            if (Math.abs(now - at) > every || !lists.equals(had) && !had.isEmpty()) try {
                ok = fetch(os, tv, now);
                if (ok) had = lists;
            } catch (IOException | JSONException | RuntimeException e) {
                os.log("guide", e);
                ok = false;
            }
            if (had.isEmpty()) had = lists;
            Thread.sleep(ok ? 10 * 60_000L : 30 * 60_000L);
        }
    }

    private static List<String> links(File dir) {
        List<String> l = new ArrayList<>();
        JSONArray mine = Playlists.all(dir);
        for (int i = 0; i < mine.length(); i++) {
            JSONArray g = mine.optJSONObject(i).optJSONArray("guide");
            for (int n = 0; g != null && n < g.length() && l.size() < 6; n++) if (!l.contains(g.optString(n))) l.add(g.optString(n));
        }
        return l;
    }

    static String plain(String s) { return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "").replaceAll("(hd|fhd|uhd|4k)$", ""); }

    /** Fetches every guide that is needed. False when none of them came. */
    static boolean fetch(Platform os, Tv tv, long now) throws IOException, JSONException, InterruptedException {
        Map<String, Map<String, List<String>>> want = new LinkedHashMap<>();
        for (String[] b : BUILT) want(want, shelf + b[1] + ".xml.gz", b[2], b[0]);
        Map<String, List<String>> names = new HashMap<>(); // the household's own playlists go by name as well
        List<String> links = links(os.dir());
        JSONArray mine = Playlists.all(os.dir());
        int n = 0;
        for (int i = 0; i < mine.length(); i++) {
            JSONArray items = mine.getJSONObject(i).getJSONArray("items");
            for (int k = 0; k < items.length() && n < CHANNELS; k++) {
                JSONObject c = items.getJSONObject(k);
                String id = c.getString("id");
                n++;
                for (String g : links) if (c.has("tvg")) want(want, g, c.getString("tvg"), id);
                List<String> l = names.get(plain(c.getString("name")));
                if (l == null) names.put(plain(c.getString("name")), l = new ArrayList<>());
                l.add(id);
            }
        }
        for (String g : links) if (!want.containsKey(g)) want.put(g, new HashMap<String, List<String>>());
        Map<String, List<JSONArray>> got = new LinkedHashMap<>();
        int came = 0;
        for (Map.Entry<String, Map<String, List<String>>> e : want.entrySet()) {
            tv.yield();
            try {
                read(e.getKey(), e.getValue(), links.contains(e.getKey()) ? names : new HashMap<String, List<String>>(), got, now, tv);
                came++;
            } catch (IOException x) {
                os.log("guide " + e.getKey(), x);
            }
        }
        if (came == 0) return false;
        JSONObject old = load(os.dir()), out = new JSONObject();
        for (Map.Entry<String, List<JSONArray>> e : got.entrySet()) {
            List<JSONArray> l = e.getValue();
            java.util.Collections.sort(l, new java.util.Comparator<JSONArray>() { public int compare(JSONArray a, JSONArray b) { return Long.compare(a.optLong(0), b.optLong(0)); } });
            JSONArray keep = new JSONArray();
            long last = 0;
            for (JSONArray p : l) if (p.getLong(0) >= last && keep.length() < EACH) { // two listings for one slot: the first stands
                keep.put(p);
                last = p.getLong(1);
            }
            out.put(e.getKey(), keep);
        }
        if (came < want.size()) for (Iterator<String> i = old.keys(); i.hasNext(); ) { // keep what a missing guide said last time
            String id = i.next();
            if (!out.has(id)) out.put(id, old.getJSONArray(id));
        }
        File t = new File(os.dir(), "guide.tmp");
        Files.write(t.toPath(), new JSONObject().put("at", now).put("on", out).toString().getBytes(StandardCharsets.UTF_8));
        if (!t.renameTo(file(os.dir()))) throw new IOException("could not save the guide");
        synchronized (Guide.class) {
            on = out;
            at = now;
            rev++;
        }
        tv.changed();
        os.log("guide for " + out.length() + " channels", null);
        return true;
    }

    private static void want(Map<String, Map<String, List<String>>> m, String link, String there, String here) {
        Map<String, List<String>> g = m.get(link);
        if (g == null) m.put(link, g = new HashMap<>());
        List<String> l = g.get(there);
        if (l == null) g.put(there, l = new ArrayList<>());
        if (!l.contains(here)) l.add(here);
    }

    private static void read(String link, final Map<String, List<String>> ids, final Map<String, List<String>> names, final Map<String, List<JSONArray>> got, final long now, final Tv tv) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 Herbcast (home use)");
        try {
            if (c.getResponseCode() != 200) throw new IOException("answered " + c.getResponseCode());
            BufferedInputStream in = new BufferedInputStream(c.getInputStream(), 65536);
            in.mark(4);
            boolean zip = in.read() == 0x1f && in.read() == 0x8b;
            in.reset();
            SAXParserFactory.newInstance().newSAXParser().parse(new Limit(zip ? new GZIPInputStream(in, 65536) : in, 300L << 20), new DefaultHandler() {
                private final Map<String, List<String>> byName = new HashMap<>();
                private final StringBuilder text = new StringBuilder();
                private List<String> to;
                private String channel = "", title = "", about = "";
                private boolean taking;
                private long start, stop;
                private int seen;

                @Override public InputSource resolveEntity(String a, String b) { return new InputSource(new StringReader("")); }

                @Override public void startElement(String u, String l, String q, Attributes a) throws SAXException {
                    taking = false;
                    if (q.equals("channel")) channel = a.getValue("id");
                    else if (q.equals("display-name")) begin(channel != null);
                    else if (q.equals("programme")) {
                        if (++seen % 2000 == 0) try {
                            tv.yield();
                        } catch (InterruptedException e) {
                            throw new SAXException("stopped");
                        }
                        String id = a.getValue("channel");
                        to = ids.get(id);
                        if (to == null) to = byName.get(id);
                        title = about = "";
                        if (to == null) return;
                        start = time(a.getValue("start"));
                        stop = time(a.getValue("stop"));
                        if (start == 0 || stop <= start || stop < now - 2 * 3_600_000L || start > now + AHEAD || stop - start > 24 * 3_600_000L) to = null;
                    } else if (q.equals("title")) begin(to != null && title.isEmpty());
                    else if (q.equals("desc")) begin(to != null && about.isEmpty());
                }

                private void begin(boolean yes) {
                    taking = yes;
                    text.setLength(0);
                }

                @Override public void characters(char[] b, int s, int n) { if (taking && text.length() < 400) text.append(b, s, Math.min(n, 400)); }

                @Override public void endElement(String u, String l, String q) throws SAXException {
                    String s = taking ? text.toString().replaceAll("\\s+", " ").trim() : "";
                    if (taking && q.equals("display-name")) {
                        List<String> it = names.get(plain(s));
                        if (it != null && !byName.containsKey(channel)) byName.put(channel, it);
                    }
                    if (taking && q.equals("title")) title = cut(s, 90);
                    if (taking && q.equals("desc")) about = cut(s, 220);
                    taking = false;
                    if (!q.equals("programme") || to == null || title.isEmpty()) return;
                    JSONArray p = new JSONArray().put(start).put(stop).put(title).put(about);
                    for (String id : to) {
                        List<JSONArray> have = got.get(id);
                        if (have == null) got.put(id, have = new ArrayList<>());
                        if (have.size() < EACH * 2) have.add(p);
                    }
                }
            });
        } catch (SAXException | javax.xml.parsers.ParserConfigurationException e) {
            throw new IOException("not a guide: " + e.getMessage());
        } finally {
            c.disconnect();
        }
    }

    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1).trim() + "\u2026" : s; }

    /** "20261229084500 +1000" as a moment, or 0. */
    static long time(String s) {
        if (s == null || !s.trim().matches("\\d{12}(\\d\\d)?(\\s*[+-]\\d{4})?(\\s*Z|\\s*UTC)?")) return 0;
        s = s.trim();
        java.util.Calendar c = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"));
        c.clear();
        boolean secs = s.matches("\\d{14}.*");
        c.set(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(4, 6)) - 1, Integer.parseInt(s.substring(6, 8)),
            Integer.parseInt(s.substring(8, 10)), Integer.parseInt(s.substring(10, 12)), secs ? Integer.parseInt(s.substring(12, 14)) : 0);
        String z = s.substring(secs ? 14 : 12).trim();
        long off = z.matches("[+-]\\d{4}") ? (Integer.parseInt(z.substring(1, 3)) * 60L + Integer.parseInt(z.substring(3, 5))) * 60_000L * (z.charAt(0) == '-' ? -1 : 1) : 0;
        return c.getTimeInMillis() - off;
    }

    /** Stops a file that would never end. */
    private static final class Limit extends java.io.FilterInputStream {
        private long left;

        Limit(InputStream in, long most) {
            super(in);
            left = most;
        }

        @Override public int read() throws IOException {
            if (--left < 0) throw new IOException("too big");
            return super.read();
        }

        @Override public int read(byte[] b, int o, int n) throws IOException {
            int r = super.read(b, o, n);
            if ((left -= Math.max(0, r)) < 0) throw new IOException("too big");
            return r;
        }
    }
}
