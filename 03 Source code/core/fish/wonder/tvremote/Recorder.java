package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Records live channels: it keeps the pieces a stream is made of, and hands them back as a stream of our own.
 * The same thing, thrown away afterwards, is what lets live TV be paused. Channels that are locked are left alone.
 */
final class Recorder {
    static final String HOLD = "hold";
    static final long LONGEST = 4 * 3_600_000L, HELD = 90 * 60_000L;
    static long room = 700L << 20;
    static int most = 3, tick = 3000;
    private static final Pattern NAME = Pattern.compile("[va]\\d{6}\\.(ts|mp4|aac)");
    static volatile Recorder me;

    private final Platform os;
    private final Tv tv;
    private final Map<String, Take> takes = new LinkedHashMap<>();
    private JSONObject book; // "recs" and "timers"
    private int rev;
    private long sleepAt;

    Recorder(Platform os, Tv tv) {
        this.os = os;
        this.tv = tv;
        try {
            book = new JSONObject(new String(Files.readAllBytes(new File(os.dir(), "recordings.json").toPath()), StandardCharsets.UTF_8));
            book.getJSONArray("recs");
            book.getJSONArray("timers");
        } catch (IOException | JSONException e) {
            book = new JSONObject();
            try {
                book.put("recs", new JSONArray()).put("timers", new JSONArray());
            } catch (JSONException x) {
                throw new IllegalStateException(x);
            }
        }
        me = this;
    }

    // ---- What there is ----

    synchronized int rev() { return rev; }

    synchronized boolean busy() { return !takes.isEmpty(); }

    synchronized long sleepAt() { return sleepAt; }

    /** The channels being recorded right now. */
    synchronized JSONArray now() {
        JSONArray l = new JSONArray();
        for (Take t : takes.values()) if (!t.id.equals(HOLD)) l.put(t.channel.optString("id"));
        return l;
    }

    synchronized byte[] shown() throws JSONException {
        JSONArray l = new JSONArray(), all = book.getJSONArray("recs");
        for (int i = all.length() - 1; i >= 0; i--) {
            JSONObject r = new JSONObject(all.getJSONObject(i).toString());
            Take t = takes.get(r.getString("id"));
            if (t != null) r.put("secs", (long) t.secs()).put("bytes", t.bytes);
            r.remove("where");
            l.put(r);
        }
        File f = os.store();
        return new JSONObject().put("recs", l).put("timers", book.getJSONArray("timers")).put("free", f.getUsableSpace()).put("usb", !f.getPath().startsWith(os.dir().getPath()))
            .toString().getBytes(StandardCharsets.UTF_8);
    }

    private synchronized void save() {
        rev++;
        try {
            File t = new File(os.dir(), "recordings.tmp");
            Files.write(t.toPath(), book.toString().getBytes(StandardCharsets.UTF_8));
            if (!t.renameTo(new File(os.dir(), "recordings.json"))) throw new IOException("not saved");
        } catch (IOException e) {
            os.log("recordings", e);
        }
        tv.changed();
    }

    private synchronized JSONObject rec(String id) {
        JSONArray l = book.optJSONArray("recs");
        for (int i = 0; i < l.length(); i++) if (l.optJSONObject(i).optString("id").equals(id)) return l.optJSONObject(i);
        return null;
    }

    private static JSONArray without(JSONArray l, String id) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < l.length(); i++) if (!l.optJSONObject(i).optString("id").equals(id)) out.put(l.opt(i));
        return out;
    }

    // ---- Asking for things ----

    /** Records a channel from now, or a programme when it comes. Returns what to tell the phone. */
    String ask(String channel, String title, long start, long end, boolean watch) throws IOException, JSONException {
        JSONObject c = Channels.find(os.asset("channels.json"), os.dir(), channel);
        if (c == null) return "That channel isn’t here any more.";
        if (!c.has("url") && !watch) return c.optString("name") + " is on YouTube, so it can’t be recorded.";
        long now = System.currentTimeMillis();
        if (end != 0 && end <= now || end != 0 && end - Math.max(start, now) > 12 * 3_600_000L) return "That programme is over.";
        if (watch || start > now + 90_000L) {
            synchronized (this) {
                JSONArray l = book.getJSONArray("timers");
                String id = channel + "-" + start / 1000 + (watch ? "w" : "r");
                if (l.length() >= 40) return "That’s the most it can wait for. Remove one first.";
                JSONArray keep = without(l, id);
                keep.put(new JSONObject().put("id", id).put("chan", channel).put("name", c.optString("name")).put("title", title).put("start", start).put("end", end).put("kind", watch ? "watch" : "rec"));
                book.put("timers", keep);
            }
            save();
            return watch ? "The TV will turn to " + title + " when it starts." : "It will record " + title + ".";
        }
        return begin(c, title, start, end == 0 ? now + LONGEST : end + 120_000L);
    }

    void forget(String timer) throws JSONException {
        synchronized (this) { book.put("timers", without(book.getJSONArray("timers"), timer)); }
        save();
    }

    private String begin(JSONObject c, String title, long start, long end) throws JSONException {
        String name = c.optString("name");
        long now = System.currentTimeMillis();
        File store = os.store();
        if (store.getUsableSpace() < room * 2) return "There isn’t enough room on the TV to record.";
        synchronized (this) {
            int n = 0;
            for (Take t : takes.values()) {
                if (t.id.equals(HOLD)) continue;
                n++;
                if (t.channel.optString("id").equals(c.optString("id"))) {
                    if (title.isEmpty() || end <= t.end) return name + " is already recording.";
                    t.end = end;
                    JSONObject r = rec(t.id);
                    if (r != null) r.put("end", end);
                    return "Recording " + title + " as well. It’s one long recording.";
                }
            }
            if (n >= most) return "It’s already recording " + n + " channels. Stop one first.";
            String id = "r" + Long.toString(now, 36);
            JSONObject r = new JSONObject().put("id", id).put("chan", c.optString("id")).put("name", name).put("logo", c.optString("logo")).put("title", title.isEmpty() ? name : title)
                .put("start", now).put("end", end).put("state", "rec").put("where", new File(store, "rec/" + id).getPath());
            book.getJSONArray("recs").put(r);
            Take t = new Take(id, c, new File(r.getString("where")), end, start > 0 && start < now ? Math.min(now - start, 3 * 3_600_000L) / 1000.0 : 0);
            takes.put(id, t);
            new Thread(t, "record").start();
        }
        save();
        return "Recording " + (title.isEmpty() ? name : title) + ".";
    }

    /** Stops the recording with this id, or of this channel. */
    void stop(String id) {
        synchronized (this) { for (Take t : takes.values()) if (t.id.equals(id) || !t.id.equals(HOLD) && t.channel.optString("id").equals(id)) t.stop = true; }
    }

    void delete(String id) throws JSONException {
        Take t;
        JSONObject r;
        synchronized (this) {
            t = takes.get(id);
            r = rec(id);
            if (t != null) t.stop = true;
            if (r == null) return;
            book.put("recs", without(book.getJSONArray("recs"), id));
        }
        save();
        if (t != null) t.done(8000);
        clear(new File(r.getString("where")));
    }

    /** Where someone got to, so that it carries on from there. */
    void got(String id, int secs) {
        JSONObject r = rec(id);
        if (r == null) return;
        try {
            r.put("at", secs);
        } catch (JSONException e) {
            return;
        }
        save();
    }

    JSONObject find(String id) { return rec(id); }

    void sleep(int minutes) {
        synchronized (this) {
            sleepAt = minutes <= 0 ? 0 : System.currentTimeMillis() + minutes * 60_000L;
            rev++;
        }
        tv.changed();
    }

    /** Only ever our own folder of pieces. */
    private static void clear(File d) {
        if (!d.getParentFile().getName().equals("rec")) return;
        File[] l = d.listFiles();
        if (l != null) for (File f : l) f.delete();
        d.delete();
    }

    // ---- Pausing live TV ----

    /** Starts keeping a channel, a little of the past included. */
    void hold(JSONObject c) {
        drop();
        File d = new File(os.store(), "rec/" + HOLD);
        clear(d);
        Take t = new Take(HOLD, c, d, System.currentTimeMillis() + HELD, 90);
        synchronized (this) { takes.put(HOLD, t); }
        new Thread(t, "hold").start();
    }

    /** Seconds kept so far: all of it, and how much of that was there at the start. */
    double[] held() {
        Take t;
        synchronized (this) { t = takes.get(HOLD); }
        return t == null ? null : new double[] {t.secs(), t.first};
    }

    void drop() {
        final Take t;
        synchronized (this) { t = takes.get(HOLD); }
        if (t == null) return;
        t.stop = true;
        t.done(5000);
        clear(t.dir);
    }

    // ---- The clock ----

    void runForever() throws InterruptedException {
        clear(new File(os.store(), "rec/" + HOLD));
        again();
        while (true) {
            try {
                tick(System.currentTimeMillis());
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                os.log("timers", e);
            }
            Thread.sleep(tick);
        }
    }

    /** Carries on with whatever was being recorded when the app last ended. */
    private synchronized void again() {
        JSONArray l = book.optJSONArray("recs");
        long now = System.currentTimeMillis();
        for (int i = 0; i < l.length(); i++) {
            JSONObject r = l.optJSONObject(i);
            if (!r.optString("state").equals("rec")) continue;
            try {
                JSONObject c = Channels.find(os.asset("channels.json"), os.dir(), r.getString("chan"));
                Take t = new Take(r.getString("id"), c, new File(r.getString("where")), r.getLong("end"), 0);
                if (c == null || r.getLong("end") < now + 30_000L) {
                    t.finish("");
                    continue;
                }
                takes.put(t.id, t);
                new Thread(t, "record").start();
            } catch (IOException | JSONException e) {
                os.log("carrying on", e);
            }
        }
    }

    void tick(long now) throws Exception {
        List<JSONObject> due = new ArrayList<>();
        boolean bed;
        synchronized (this) {
            JSONArray l = book.getJSONArray("timers"), keep = new JSONArray();
            for (int i = 0; i < l.length(); i++) {
                JSONObject t = l.getJSONObject(i);
                boolean rec = t.getString("kind").equals("rec");
                if (t.getLong("start") - (rec ? 45_000L : 0) > now) keep.put(t);
                else if (rec ? t.getLong("end") > now + 60_000L : t.getLong("start") > now - 10 * 60_000L) due.add(t);
            }
            if (keep.length() != l.length()) book.put("timers", keep);
            bed = sleepAt != 0 && now >= sleepAt;
            if (bed) sleepAt = 0;
        }
        if (bed && os.awake()) tv.power(false);
        if (due.isEmpty()) {
            if (bed) save();
            return;
        }
        save();
        for (JSONObject t : due) {
            if (t.getString("kind").equals("watch")) {
                if (os.awake() && tv.wants(t.getString("chan"), false)) tv.tune(); // never turns the TV on by itself
                continue;
            }
            JSONObject c = Channels.find(os.asset("channels.json"), os.dir(), t.getString("chan"));
            String said = c == null ? "" : begin(c, t.getString("title"), t.getLong("start"), t.getLong("end") + 120_000L);
            if (!said.startsWith("Recording ")) os.log("timer: " + said, null);
        }
    }

    // ---- Handing it back ----

    /** A file of a recording: the lists it is made of, or one of the pieces. Null if there is no such thing. */
    Object file(String id, String name) throws IOException {
        File d;
        boolean done;
        String master;
        synchronized (this) {
            Take t = takes.get(id);
            JSONObject r = rec(id);
            if (t == null && r == null) return null;
            d = t != null ? t.dir : new File(r.optString("where"));
            done = t == null;
        }
        if (NAME.matcher(name).matches()) {
            File f = new File(d, name);
            return f.isFile() ? f : null;
        }
        File apart = new File(d, "a.txt");
        if (name.equals("index.m3u8") && apart.isFile()) {
            File m = new File(d, "master.txt");
            master = m.isFile() ? new String(Files.readAllBytes(m.toPath()), StandardCharsets.UTF_8) : "BANDWIDTH=4000000";
            return ("#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"a\",DEFAULT=YES,AUTOSELECT=YES,URI=\"a.m3u8\"\n#EXT-X-STREAM-INF:" + master + ",AUDIO=\"a\"\nv.m3u8\n").getBytes(StandardCharsets.UTF_8);
        }
        if (!name.equals("index.m3u8") && !name.equals("v.m3u8") && !name.equals("a.m3u8")) return null;
        File l = new File(d, name.equals("a.m3u8") ? "a.txt" : "v.txt");
        return l.isFile() ? list(new String(Files.readAllBytes(l.toPath()), StandardCharsets.UTF_8), done).getBytes(StandardCharsets.UTF_8) : null;
    }

    private static String list(String lines, boolean done) {
        StringBuilder s = new StringBuilder();
        double longest = 1;
        String map = "-";
        boolean first = true, mp4 = false;
        for (String l : lines.split("\n")) {
            String[] p = l.split("\t");
            if (p.length < 4) continue; // the last line may be half written
            longest = Math.max(longest, Double.parseDouble(p[0]));
            if (!first && p[1].equals("1")) s.append("#EXT-X-DISCONTINUITY\n");
            if (!p[2].equals("-") && !p[2].equals(map)) {
                s.append("#EXT-X-MAP:URI=\"").append(p[2]).append("\"\n");
                map = p[2];
                mp4 = true;
            }
            s.append("#EXTINF:").append(p[0]).append(",\n").append(p[3]).append('\n');
            first = false;
        }
        return "#EXTM3U\n#EXT-X-VERSION:" + (mp4 ? 6 : 3) + "\n#EXT-X-TARGETDURATION:" + (int) Math.ceil(longest) + "\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:" + (done ? "VOD" : "EVENT") + "\n" + s + (done ? "#EXT-X-ENDLIST\n" : "");
    }

    // ---- One recording ----

    private final class Take implements Runnable {
        final String id;
        final JSONObject channel;
        final File dir;
        volatile long end;
        final double back;
        volatile boolean stop;
        volatile long bytes;
        volatile double first = -1;
        private final List<Track> tracks = new ArrayList<>();
        private boolean ended;

        Take(String id, JSONObject channel, File dir, long end, double back) {
            this.id = id;
            this.channel = channel;
            this.dir = dir;
            this.end = end;
            this.back = back;
        }

        double secs() {
            synchronized (tracks) { return tracks.isEmpty() ? 0 : tracks.get(0).secs; }
        }

        synchronized void done(long ms) {
            try {
                for (long till = System.currentTimeMillis() + ms; !ended && System.currentTimeMillis() < till; ) wait(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        public void run() {
            Thread.currentThread().setPriority(Thread.MIN_PRIORITY + 1);
            String why = "";
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) throw new Sorry("There’s nowhere to save it.");
                String ua = channel.optString("ua");
                int fails = 0;
                while (!stop && System.currentTimeMillis() < end) {
                    try {
                        if (tracks.isEmpty()) open(ua);
                        long next = 4000;
                        for (Track t : tracks) next = Math.min(next, t.poll());
                        if (first < 0) first = secs();
                        fails = 0;
                        if (dir.getUsableSpace() < room) throw new Sorry("It stopped because the TV ran out of room.");
                        pause(next);
                    } catch (Sorry e) {
                        throw e;
                    } catch (IOException | RuntimeException e) {
                        if (fails++ == 0) os.log("recording " + channel.optString("name"), e);
                        for (Track t : tracks) t.gap = true;
                        if (fails > 20 && secs() == 0) throw new Sorry("The channel wasn’t playing.");
                        pause(Math.min(30000, 1500L * fails));
                    }
                }
            } catch (Sorry e) {
                why = e.getMessage();
            } catch (InterruptedException e) {
                why = "It was cut short.";
            } catch (Throwable e) {
                os.log("recording", e);
                why = "It was cut short.";
            }
            finish(why);
        }

        private void pause(long ms) throws InterruptedException { for (long t = System.currentTimeMillis() + ms; !stop && System.currentTimeMillis() < t; ) Thread.sleep(Math.min(200, ms)); }

        void finish(String why) {
            synchronized (Recorder.this) {
                if (takes.get(id) == this) takes.remove(id);
                JSONObject r = rec(id);
                if (r != null) try {
                    if (tracks.isEmpty()) try { // carried on from before
                        track("v", "", "");
                    } catch (IOException e) {
                        os.log("recording", e);
                    }
                    boolean some = secs() > 5;
                    r.put("state", some ? "done" : "failed").put("secs", (long) secs()).put("bytes", bytes).put("why", some || !why.isEmpty() ? why : "The channel wasn’t playing.");
                } catch (JSONException e) {
                    os.log("recording", e);
                }
            }
            if (!id.equals(HOLD)) save();
            synchronized (this) {
                ended = true;
                notifyAll();
            }
        }

        private void track(String kind, String link, String ua) throws IOException {
            Track t = new Track(this, kind, link, ua);
            synchronized (tracks) { tracks.add(t); }
        }

        /** Picks a quality, 720 lines at most, and the sound if that comes apart. */
        private void open(String ua) throws IOException, Sorry {
            String[] at = {channel.optString("url")};
            String text = new String(get(at, ua, "", 6 << 20), StandardCharsets.UTF_8), sound = "";
            if (!text.contains("#EXTM3U")) throw new Sorry("This kind of channel can’t be recorded.");
            if (text.contains("#EXT-X-STREAM-INF")) {
                String[] l = text.split("\r?\n");
                String best = "", about = "";
                long score = Long.MIN_VALUE;
                for (int i = 0; i < l.length; i++) {
                    if (!l[i].startsWith("#EXT-X-STREAM-INF")) continue;
                    int n = i + 1;
                    while (n < l.length && (l[n].trim().isEmpty() || l[n].startsWith("#"))) n++;
                    if (n == l.length) break;
                    long rate = num(attr(l[i], "BANDWIDTH"));
                    String size = attr(l[i], "RESOLUTION");
                    long tall = size.contains("x") ? num(size.substring(size.indexOf('x') + 1)) : 0;
                    long s = tall > 720 || rate > 5_600_000L ? -rate : rate;
                    if (s > score) {
                        score = s;
                        best = l[n].trim();
                        about = l[i];
                    }
                }
                String group = attr(about, "AUDIO");
                for (String x : l) if (!group.isEmpty() && x.startsWith("#EXT-X-MEDIA") && attr(x, "GROUP-ID").equals(group) && !attr(x, "URI").isEmpty() && (sound.isEmpty() || attr(x, "DEFAULT").equals("YES"))) sound = new URL(new URL(at[0]), attr(x, "URI")).toString();
                StringBuilder m = new StringBuilder("BANDWIDTH=").append(Math.max(1, num(attr(about, "BANDWIDTH"))));
                if (attr(about, "RESOLUTION").matches("\\d+x\\d+")) m.append(",RESOLUTION=").append(attr(about, "RESOLUTION"));
                if (attr(about, "CODECS").matches("[\\w., -]+")) m.append(",CODECS=\"").append(attr(about, "CODECS")).append('"');
                Files.write(new File(dir, "master.txt").toPath(), m.toString().getBytes(StandardCharsets.UTF_8));
                at[0] = new URL(new URL(at[0]), best).toString();
            }
            track("v", at[0], ua);
            if (!sound.isEmpty()) track("a", sound, ua);
        }
    }

    private static final class Sorry extends Exception {
        Sorry(String why) { super(why); }
    }

    /** One list of pieces: the picture, or the sound. */
    private final class Track {
        private final Take take;
        private final String kind, link, ua;
        private final File list;
        volatile double secs;
        boolean gap;
        private long last = -1;
        private int n;
        private String map = "-", mapFrom = "";

        Track(Take take, String kind, String link, String ua) throws IOException {
            this.take = take;
            this.kind = kind;
            this.link = link;
            this.ua = ua;
            list = new File(take.dir, kind + ".txt");
            if (list.isFile()) for (String l : new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8).split("\n")) { // carrying on
                String[] p = l.split("\t");
                if (p.length < 4) continue;
                secs += Double.parseDouble(p[0]);
                take.bytes += new File(take.dir, p[3]).length();
                n = Integer.parseInt(p[3].substring(1, 7));
                gap = true;
            }
        }

        /** Takes whatever is new. Returns how long to wait before looking again. */
        long poll() throws IOException, Sorry, InterruptedException {
            String[] at = {link};
            String text = new String(get(at, ua, "", 6 << 20), StandardCharsets.UTF_8);
            if (!text.contains("#EXTM3U")) throw new IOException("not a list");
            List<Piece> l = parse(text, at[0]);
            if (l.isEmpty()) return 2000;
            int from = 0;
            if (last < 0) { // where to begin: the newest few, or further back if someone wants the start of a programme
                double have = 0;
                from = l.size();
                while (from > 0 && (have < take.back || l.size() - from < 3)) have += l.get(--from).secs;
            } else if (l.get(l.size() - 1).at < last - 50) { // the channel started counting afresh
                gap = true;
            } else {
                while (from < l.size() && l.get(from).at <= last) from++;
                if (from < l.size() && l.get(from).at > last + 1) gap = true;
            }
            double shortest = 10;
            for (int i = from; i < l.size() && !take.stop; i++) {
                Piece p = l.get(i);
                shortest = Math.min(shortest, p.secs);
                if (p.locked) throw new Sorry("This channel is locked, so it can’t be recorded.");
                if (!p.map.isEmpty() && !p.map.equals(mapFrom)) {
                    map = keep(p.map, p.mapRange);
                    mapFrom = p.map;
                }
                String f = null;
                for (int t = 0; t < 3 && f == null && !take.stop; t++) try {
                    f = keep(p.link, p.range);
                } catch (IOException e) {
                    Thread.sleep(400L * (t + 1));
                }
                last = p.at;
                if (f == null) {
                    gap = true;
                    continue;
                }
                try (OutputStream o = new FileOutputStream(list, true)) {
                    o.write((String.format(java.util.Locale.ROOT, "%.3f", p.secs) + "\t" + (p.cut || gap ? 1 : 0) + "\t" + map + "\t" + f + "\n").getBytes(StandardCharsets.UTF_8));
                }
                gap = false;
                secs += p.secs;
                if (i % 20 == 19 && take.dir.getUsableSpace() < room) break;
            }
            return (long) Math.max(1000, Math.min(4000, shortest * 500));
        }

        private String keep(String from, String range) throws IOException {
            String path = from.split("[?#]")[0].toLowerCase(java.util.Locale.ROOT);
            String name = String.format(java.util.Locale.ROOT, "%s%06d.%s", kind, ++n, path.matches(".*\\.(mp4|m4s|m4v|m4a|cmfv|cmfa|init)$") ? "mp4" : path.endsWith(".aac") ? "aac" : "ts");
            byte[] b = get(new String[] {from}, ua, range, 60 << 20);
            if (b.length == 0) throw new IOException("empty");
            Files.write(new File(take.dir, name).toPath(), b);
            take.bytes += b.length;
            return name;
        }
    }

    private static final class Piece {
        String link = "", range = "", map = "", mapRange = "";
        double secs;
        long at;
        boolean cut, locked;
    }

    /** A lighter version of a channel, for when several play at once. The link itself if there is none. */
    static String small(JSONObject c) {
        String[] at = {c.optString("url")};
        try {
            String text = new String(get(at, c.optString("ua"), "", 2 << 20), StandardCharsets.UTF_8), best = "";
            if (!text.contains("#EXT-X-STREAM-INF") || text.contains("#EXT-X-MEDIA:TYPE=AUDIO") && Pattern.compile("TYPE=AUDIO[^\n]*URI=").matcher(text).find()) return c.optString("url");
            long score = Long.MIN_VALUE;
            String[] l = text.split("\r?\n");
            for (int i = 0; i + 1 < l.length; i++) {
                if (!l[i].startsWith("#EXT-X-STREAM-INF")) continue;
                int n = i + 1;
                while (n < l.length - 1 && (l[n].trim().isEmpty() || l[n].startsWith("#"))) n++;
                String size = attr(l[i], "RESOLUTION");
                long tall = size.contains("x") ? num(size.substring(size.indexOf('x') + 1)) : 480, rate = num(attr(l[i], "BANDWIDTH")), s = tall > 480 ? -tall * 1000 : tall * 1000 + Math.min(999, rate / 10000);
                if (s > score) {
                    score = s;
                    best = l[n].trim();
                }
            }
            return best.isEmpty() ? c.optString("url") : new URL(new URL(at[0]), best).toString();
        } catch (IOException | RuntimeException e) {
            return c.optString("url");
        }
    }

    private static List<Piece> parse(String text, String base) throws IOException {
        List<Piece> l = new ArrayList<>();
        long at = 0, next = 0;
        double secs = 0;
        boolean cut = false, locked = false;
        String map = "", mapRange = "", range = "";
        URL here = new URL(base);
        for (String x : text.split("\r?\n")) {
            x = x.trim();
            if (x.startsWith("#EXT-X-MEDIA-SEQUENCE:")) at = num(x.substring(22));
            else if (x.startsWith("#EXTINF:")) secs = Double.parseDouble(x.substring(8).split(",")[0].trim());
            else if (x.equals("#EXT-X-DISCONTINUITY")) cut = true;
            else if (x.startsWith("#EXT-X-KEY:")) locked = !attr(x, "METHOD").equals("NONE");
            else if (x.startsWith("#EXT-X-MAP:")) {
                map = new URL(here, attr(x, "URI")).toString();
                mapRange = range(attr(x, "BYTERANGE"), 0);
            } else if (x.startsWith("#EXT-X-BYTERANGE:")) {
                range = range(x.substring(17), next);
                next = num(range.substring(range.indexOf('-') + 1)) + 1;
            } else if (!x.isEmpty() && !x.startsWith("#")) {
                Piece p = new Piece();
                p.link = new URL(here, x).toString();
                p.range = range;
                p.map = map;
                p.mapRange = mapRange;
                p.secs = secs;
                p.at = at++;
                p.cut = cut;
                p.locked = locked;
                l.add(p);
                cut = false;
                range = "";
            }
        }
        return l;
    }

    /** "500@1000" as "1000-1499". */
    private static String range(String s, long next) {
        if (s.isEmpty()) return "";
        long n = num(s), o = s.contains("@") ? num(s.substring(s.indexOf('@') + 1)) : next;
        return o + "-" + (o + n - 1);
    }

    private static long num(String s) {
        Matcher m = Pattern.compile("\\d+").matcher(s);
        return m.find() && m.group().length() < 18 ? Long.parseLong(m.group()) : 0;
    }

    static String attr(String l, String name) {
        Matcher m = Pattern.compile("[:,]" + name + "=(?:\"([^\"]*)\"|([^,\"]*))").matcher(l);
        return m.find() ? m.group(1) != null ? m.group(1) : m.group(2).trim() : "";
    }

    private static byte[] get(String[] at, String ua, String range, int most) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(at[0]).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        if (!ua.isEmpty()) c.setRequestProperty("User-Agent", ua);
        if (!range.isEmpty()) c.setRequestProperty("Range", "bytes=" + range);
        try {
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("answered " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream(Math.max(8192, Math.min(c.getContentLength(), most)));
                byte[] b = new byte[32768];
                for (int n; (n = in.read(b)) > 0; ) {
                    o.write(b, 0, n);
                    if (o.size() > most) throw new IOException("too big");
                }
                at[0] = c.getURL().toString();
                byte[] all = o.toByteArray();
                if (!range.isEmpty() && code == 200) { // it sent the lot
                    int a = (int) num(range), z = (int) num(range.substring(range.indexOf('-') + 1));
                    if (z < all.length) all = Arrays.copyOfRange(all, a, z + 1);
                }
                return all;
            }
        } finally {
            c.disconnect();
        }
    }
}
