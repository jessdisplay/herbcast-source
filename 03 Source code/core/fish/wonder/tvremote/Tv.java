package fish.wonder.tvremote;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;

/** Works the TV through its debug bridge: presses buttons, opens apps, and sees what is on. */
final class Tv {
    interface Listener { void changed(); }

    private static final int POWER = 26, SLEEP = 223, WAKEUP = 224;
    private static final Pattern FOCUS = Pattern.compile("mCurrentFocus=Window\\{\\S+ u\\d+ ([\\w.]+)/");
    private static final Pattern SAFE_LINK = Pattern.compile("https://[\\w./?=&%:~+#,@!-]+");

    private final Platform os;
    private final Properties cfg = new Properties();
    private final Identity me;
    /**
     * A small script on the TV, outside this app, that starts the app again whenever phones can't get in.
     * An update ends the app, and some TVs then stop it from starting by itself. That once left everyone without a remote.
     * Asking politely comes first. If the TV ignores that, it opens the app's screen, which closes itself at once.
     */
    static final String NURSE = "setsid sh -c '"
        + "P=fish.wonder.tvremote; F=/data/local/tmp/herbcast.watch; echo $$ > $F; n=0; w=10; "
        + "up() { if cat /proc/net/tcp > /dev/null 2>&1; then cat /proc/net/tcp /proc/net/tcp6 2> /dev/null | grep -q \":20B9 [0-9A-F]*:0000 0A\"; else pidof $P > /dev/null; fi; }; "
        + "while sleep $w && [ \"$(cat $F)\" = $$ ]; do "
        + "if up; then n=0; w=10; continue; fi; "
        + "n=$((n+1)); w=5; "
        + "if [ $n = 2 ] || [ $n = 3 ]; then am broadcast -n $P/.BootReceiver -a " + "fish.wonder.tvremote.AGAIN; fi; "
        + "if [ $n -gt 3 ]; then pm path $P || exit; am start -n $P/.MainActivity --ez quiet true; w=15; fi; "
        + "if [ $n -gt 12 ]; then w=120; fi; "
        + "done' < /dev/null > /dev/null 2>&1 &";

    private final Object wake = new Object();
    private boolean kicked;
    private volatile boolean ask;
    private volatile long watchedUntil;

    // Guarded by this.
    private String phase = "connecting", pkg = "", opening = "", error = "", why = "", seen = "";
    private String again;
    private long againUntil;
    private Adb adb;
    private Adb.Stream keys;
    private final List<long[]> pending = new ArrayList<>();
    Listener listener = new Listener() { public void changed() { } };

    Tv(Platform os) throws Exception {
        this.os = os;
        Identity known = null;
        File f = new File(os.dir(), "settings.txt");
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                cfg.load(in);
                known = new Identity(java.util.Base64.getDecoder().decode(cfg.getProperty("key")));
            } catch (Exception e) {
                os.log("settings unreadable, starting fresh", e);
                cfg.clear();
            }
        }
        if (known == null) {
            known = Identity.create();
            cfg.setProperty("key", java.util.Base64.getEncoder().encodeToString(known.keyDer));
            File tmp = new File(os.dir(), "settings.tmp");
            try (OutputStream o = new FileOutputStream(tmp)) { cfg.store(o, null); }
            if (!tmp.renameTo(f)) throw new IOException("could not save settings");
        }
        me = known;
    }

    synchronized String phase() { return phase; }

    JSONObject state() throws JSONException {
        boolean on = os.awake();
        JSONObject o = new JSONObject();
        synchronized (this) {
            o.put("phase", phase).put("on", on).put("pkg", pkg).put("opening", opening).put("error", error).put("why", why);
            o.put("home", !pkg.isEmpty() && os.isHome(pkg)).put("app", pkg.isEmpty() ? "" : os.label(pkg)).put("channel", channel()).put("tuning", tuning).put("lists", lists).put("checked", Checker.done());
        }
        return o.put("muted", os.muted()).put("level", os.level());
    }

    private void set(String newPhase, String newError) {
        synchronized (this) {
            phase = newPhase;
            error = newError;
        }
        listener.changed();
    }

    void clearError() {
        synchronized (this) {
            if (error.isEmpty()) return;
            error = "";
        }
        listener.changed();
    }

    void kick() {
        synchronized (wake) {
            kicked = true;
            wake.notifyAll();
        }
    }

    private void rest(long ms) throws InterruptedException {
        synchronized (wake) {
            if (!kicked) wake.wait(ms);
            kicked = false;
        }
    }

    /** A phone is looking, so keep an eye on what the TV shows. */
    void watched() { watchedUntil = System.nanoTime() + 8_000_000_000L; }

    // ---- Getting in ----

    /** Has the TV ask, on its own screen, whether this app may control it. */
    void startPairing() {
        ask = true;
        kick();
    }

    void stopPairing() {
        ask = false;
        Adb a;
        synchronized (this) { a = adb; }
        if (a == null) set("setup", "");
    }

    void runForever() throws InterruptedException {
        int fails = 0;
        while (true) {
            boolean asking = ask;
            ask = false;
            Adb a = null;
            try {
                a = Adb.connect(me, !asking ? null : new Runnable() { public void run() { set("pairing", ""); } }, 90000);
                String apk = os.apk();
                Adb.Stream k = a.open("CLASSPATH='" + apk + "' app_process / fish.wonder.tvremote.Shell 2>&1");
                String hello = k.await("ready\n", 15000);
                if (!hello.contains("ready\n")) throw new IOException("the button helper didn’t start: " + brief(hello));
                synchronized (this) {
                    adb = a;
                    keys = k;
                    why = "";
                }
                fails = 0;
                // Keep the TV from putting this app to sleep while something bigger is on.
                a.run("cmd deviceidle whitelist +fish.wonder.tvremote; cmd appops set fish.wonder.tvremote RUN_ANY_IN_BACKGROUND allow", 5000);
                a.run(NURSE, 5000);
                // Some TVs cut their Wi-Fi in standby unless this is on. Then no phone can turn them on.
                a.run("settings put global stay_on_while_plugged_in 7; settings put global wifi_sleep_policy 2", 5000);
                tell("h"); // plug in the pretend remote, so every app sees a real one
                set("ready", "");
                flush();
                boolean idle = false;
                while (a.alive() && k.open()) {
                    boolean watched = System.nanoTime() < watchedUntil;
                    // A connection can die without a word. Find out as soon as someone picks up a phone, not at their first press.
                    if (watched && (idle || !look(a)) && !a.answers(4000)) throw new IOException("the TV stopped answering");
                    idle = !watched;
                    rest(2500);
                }
                throw new IOException("the TV closed the connection: " + brief(k.await("", 0)));
            } catch (Adb.NotAllowed e) {
                set("setup", e.getMessage());
                rest(600000);
            } catch (Exception e) {
                if (e instanceof InterruptedException) throw (InterruptedException) e;
                os.log("connection ended", e);
                boolean off = e instanceof ConnectException;
                synchronized (this) { why = off ? "" : brief(e.getClass().getSimpleName() + " " + e.getMessage()) + "\n" + os.about(); }
                if (++fails >= 3) set(off ? "switch" : "offline", "");
                else set("connecting", "");
                if (asking) ask = true;
                rest(fails >= 3 ? 3000 : 700);
            } finally {
                synchronized (this) {
                    adb = null;
                    keys = null;
                }
                if (a != null) a.close();
            }
        }
    }

    private static String brief(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 220 ? s.substring(s.length() - 220) : s;
    }

    /** How the helper is getting on, for finding faults. */
    String helper() throws InterruptedException {
        Adb.Stream k;
        synchronized (this) { k = keys; }
        String s = k == null ? "" : k.await("", 0);
        int i = s.lastIndexOf("pad ");
        return i < 0 ? "" : ", " + brief(s.substring(i));
    }

    /** Sees which app is on screen, and tells the phones if anything changed. */
    private boolean look(Adb a) throws IOException, InterruptedException {
        String said = a.run("dumpsys window | grep mCurrentFocus", 4000);
        Matcher m = FOCUS.matcher(said);
        String now = null;
        while (m.find()) now = m.group(1);
        boolean news;
        synchronized (this) {
            if (now != null) pkg = now;
            if (!pkg.equals(YOUTUBE)) tuned = "";
            String s = pkg + channel() + os.awake() + os.muted() + os.level();
            news = !s.equals(seen);
            seen = s;
        }
        if (news) listener.changed();
        return !said.isEmpty();
    }

    private void lookSoon(final long ms) {
        Web.go(os, "look", new Web.Work() {
            public void run() throws Exception {
                Thread.sleep(ms);
                Adb a;
                synchronized (Tv.this) { a = adb; }
                if (a != null) look(a);
            }
        });
    }

    // ---- Remote control ----

    private boolean tell(String line) {
        Adb.Stream k;
        synchronized (this) { k = keys; }
        if (k == null) return false;
        try {
            k.write((line + "\n").getBytes(StandardCharsets.US_ASCII));
            return true;
        } catch (Exception e) {
            os.log("button", e);
            k.close();
            kick();
            return false;
        }
    }

    private String run(String command) {
        Adb a;
        synchronized (this) { a = adb; }
        try {
            return a == null ? "" : a.run(command, 8000);
        } catch (Exception e) {
            os.log("command", e);
            return "";
        }
    }

    private final java.util.concurrent.LinkedBlockingQueue<long[]> presses = new java.util.concurrent.LinkedBlockingQueue<>(400);
    private volatile long used;

    /** Lets background work step aside while someone is using the remote. */
    void yield() throws InterruptedException {
        for (int i = 0; i < 120 && used != 0 && System.nanoTime() - used < 6_000_000_000L; i++) Thread.sleep(500);
    }

    /** One press (dir 3), or the start (1) or end (2) of a long press. Never waits for the TV. */
    void key(long code, long dir) {
        used = System.nanoTime();
        presses.offer(new long[] {code, dir, used});
    }

    /** Hands the presses to the TV one at a time, in order. */
    void pressForever() throws InterruptedException {
        while (true) {
            long[] p = presses.take();
            if (p[1] == 3 && System.nanoTime() - p[2] > 8_000_000_000L) continue; // too old to still be wanted
            press(p[0], p[1]);
        }
    }

    private void press(long code, long dir) {
        if (tell("p " + code + " " + dir)) {
            final String go;
            synchronized (this) {
                go = code == 23 && dir == 3 && System.nanoTime() < againUntil ? again : null;
                if (code == 23) again = null;
            }
            if (go != null) Web.go(os, "again", new Web.Work() {
                public void run() throws Exception {
                    Thread.sleep(3500);
                    Tv.this.run(go);
                }
            });
            if (!os.channel().isEmpty() && (code == 19 || code == 20)) Web.go(os, "zap", new Web.Work() { // the player changes channel
                public void run() throws Exception {
                    Thread.sleep(200);
                    listener.changed();
                }
            });
            if (dir != 1 && (code == 3 || code == 4 || code == 23 || code == 24 || code == 25 || code == 164)) lookSoon(code > 23 ? 120 : 900);
            return;
        }
        if (os.press(code)) { // sound works even without the bridge
            listener.changed();
        } else if (dir == 3) { // keep a press made while reconnecting
            synchronized (this) {
                if (pending.size() < 8) pending.add(new long[] {code, System.nanoTime()});
            }
        }
        kick();
    }

    private void flush() {
        List<long[]> waiting;
        synchronized (this) {
            waiting = new ArrayList<>(pending);
            pending.clear();
        }
        for (long[] k : waiting) if (System.nanoTime() - k[1] < 8_000_000_000L) tell("p " + k[0] + " 3");
    }

    void text(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        if (b.length > 0 && b.length <= 2000) tell("t " + java.util.Base64.getEncoder().encodeToString(b));
    }

    private boolean until(boolean awake, long ms) throws InterruptedException {
        for (long end = System.nanoTime() + ms * 1_000_000L; System.nanoTime() < end; Thread.sleep(80)) if (os.awake() == awake) return true;
        return os.awake() == awake;
    }

    /** Turns the TV on or off, whichever way it is now. */
    void power(boolean want) throws InterruptedException {
        if (os.awake() != want) {
            if (want) os.wake();
            tell("k " + (want ? WAKEUP : SLEEP) + " 3");
            if (!until(want, 2500)) {
                tell("k " + POWER + " 3");
                if (!until(want, 5000)) set(phase(), want ? "The TV didn’t turn on. Use the button on the TV." : "The TV didn’t turn off.");
            }
        }
        listener.changed();
    }

    /** A message for the phones. */
    void say(String s) { set(phase(), s); }

    void changed() { listener.changed(); }

    /** Plays a recording, or several channels at once. The words are already known to be plain. */
    String show(String what) throws InterruptedException {
        for (int i = 0; i < 60 && !phase().equals("ready"); i++) Thread.sleep(100);
        if (!phase().equals("ready")) return "The TV isn’t answering.";
        if (!os.awake()) {
            power(true);
            if (!os.awake()) return "The TV didn’t turn on.";
            Thread.sleep(1500);
        }
        run("am start -n " + ME + what + " 2>&1");
        lookSoon(700);
        return "";
    }

    /** Hands the TV a newer copy of this app, and returns what it said. */
    String install(byte[] apk) throws IOException, InterruptedException {
        Adb a;
        synchronized (this) { a = adb; }
        if (a == null) throw new IOException("not connected");
        try (Adb.Stream s = a.open("cmd package install -r -S " + apk.length + " 2>&1")) {
            for (int i = 0; i < apk.length; i += Adb.MAX) s.write(java.util.Arrays.copyOfRange(apk, i, Math.min(apk.length, i + Adb.MAX)));
            return brief(s.await(null, 90000));
        }
    }

    void askForPicture() { run(view("tvremote://mirror", "fish.wonder.tvremote")); }

    /** Looks a show up in the TV's own search, which lists every app that has it. */
    void find(String name) throws InterruptedException {
        if (!os.awake()) power(true);
        try {
            run(view("tvremote://search?q=" + URLEncoder.encode(name, "UTF-8"), "fish.wonder.tvremote"));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        lookSoon(1500);
    }

    private static final String ME = "fish.wonder.tvremote", YOUTUBE = "com.google.android.youtube.tv";
    private String tuned = "", tuning = "";
    private boolean fromScreen;
    private int lists;

    /** The free channel on screen, or an empty string. */
    private String channel() {
        String c = os.channel();
        return !c.isEmpty() ? c : pkg.equals(YOUTUBE) ? tuned : "";
    }

    /** Notes which free channel was tapped. True if nothing is on its way yet, so that tune has to be called. */
    boolean wants(String id, boolean screen) {
        boolean first;
        synchronized (this) {
            first = tuning.isEmpty();
            tuning = id; // the last one tapped wins
            fromScreen = screen;
            error = "";
        }
        listener.changed();
        return first && !id.isEmpty();
    }

    /** Puts the wanted channel on the TV. */
    void tune() throws Exception {
        String id = "", msg = "";
        JSONObject c = null;
        try {
            while (true) {
                synchronized (this) {
                    if (tuning.equals(id)) break;
                    id = tuning;
                }
                c = Channels.find(os.asset("channels.json"), os.dir(), id);
                msg = c == null ? "" : tryTune(c);
            }
        } finally {
            synchronized (this) {
                tuning = "";
                tuned = c != null && msg.isEmpty() && !c.has("url") ? id : "";
                error = msg;
            }
            listener.changed();
        }
    }

    /** Some channels came or went, so the phones should fetch the list again. */
    void guideChanged() {
        synchronized (this) { lists++; }
        listener.changed();
    }

    /** Adds or removes a free playlist, and tells the phones how it went. */
    void playlist(String link, boolean add) {
        String msg = "";
        try {
            if (add) {
                int n = Playlists.add(os.dir(), link, System.currentTimeMillis());
                msg = n + (n == 1 ? " channel added." : " channels added.");
            }
            else Playlists.remove(os.dir(), link);
            synchronized (this) { lists++; }
        } catch (Playlists.Refused e) {
            msg = e.getMessage();
        } catch (IOException | JSONException e) {
            os.log("playlist", e);
            msg = "That link didn’t work: " + brief(String.valueOf(e.getMessage()));
        }
        synchronized (this) { error = msg; }
        listener.changed();
    }

    private String tryTune(JSONObject c) throws InterruptedException {
        String name = c.optString("name"), bad = name + " didn’t start. Try it again.";
        if (!c.has("url")) {
            boolean has = false;
            for (Platform.App a : os.apps()) has |= a.id.equals(YOUTUBE);
            if (!has) return name + " needs the YouTube app on the TV.";
            String link;
            try {
                link = Channels.link(c);
            } catch (IOException e) {
                os.log("channel", e);
                return tryOpen(YOUTUBE, "https://www.youtube.com/channel/" + c.optString("yt")); // its own page, then
            }
            if (link.isEmpty()) return name + " has nothing on right now.";
            return tryOpen(YOUTUBE, link);
        }
        for (int i = 0; i < 60 && !phase().equals("ready"); i++) Thread.sleep(100);
        if (!phase().equals("ready")) return "The TV isn’t answering.";
        if (!os.awake()) {
            power(true);
            if (!os.awake()) return "The TV didn’t turn on.";
            Thread.sleep(1500);
        }
        String id = c.optString("id");
        if (!id.matches("[a-z0-9]+")) return bad;
        boolean back;
        synchronized (this) { back = fromScreen; }
        run("am start -n " + ME + "/.PlayerActivity --es channel " + id + (back ? " --ez back true" : "") + " 2>&1"); // Back then returns to Herbcast
        for (int i = 0; i < 32; i++) {
            if (os.channel().equals(id)) {
                lookSoon(300);
                return "";
            }
            Thread.sleep(250);
        }
        return bad;
    }

    /** Free, legal services in Australia that the phone can offer to add. */
    private static final List<String> FREE = java.util.Arrays.asList("ABC iview", "SBS On Demand", "7plus", "9Now", "10", "Tubi", "Plex", "Kanopy", "Brollie", "RetroCrush", "DAZN", "Disney+", "MLB");
    private static final String STORE = "com.android.vending";

    /** Brings one of them up in the TV's own app store. Installing it is up to whoever holds the phone. */
    void add(String name) throws InterruptedException {
        if (!FREE.contains(name)) return;
        for (int i = 0; i < 60 && !phase().equals("ready"); i++) Thread.sleep(100);
        if (!os.awake()) {
            power(true);
            Thread.sleep(1500);
        }
        String q = name.equals("10") ? "10 play network ten" : name.equals("Brollie") ? "Brollie Umbrella" : name.equals("Disney+") ? "Disney Plus" : name;
        run(view("market://search?q=" + q.replace(" ", "%20") + "&c=apps", STORE));
        String msg = inFront(STORE, 8000) ? "" : "The TV’s app store didn’t open. Open it on the TV and search for " + name + ".";
        synchronized (this) { error = msg; }
        listener.changed();
    }

    /** The link is already known to hold nothing the TV's shell would trip over. */
    private static String view(String link, String id) { return "am start -a android.intent.action.VIEW -d '" + link + "' -p " + id + " 2>&1"; }

    /** Opens an app, turning the TV on first if needed, and checks that it came up. */
    void open(String id, String url) throws InterruptedException {
        boolean mine = false;
        for (Platform.App a : os.apps()) mine |= a.id.equals(id);
        if (!mine || !id.matches("[\\w.]+")) return;
        synchronized (this) {
            if (!opening.isEmpty()) return;
            opening = id;
            tuned = "";
            error = "";
        }
        listener.changed();
        String msg = "";
        try {
            msg = tryOpen(id, url);
        } finally {
            synchronized (this) {
                opening = "";
                error = msg;
            }
            listener.changed();
        }
    }

    private boolean inFront(String id, long ms) throws InterruptedException {
        for (long end = System.nanoTime() + ms * 1_000_000L; ; Thread.sleep(250)) {
            Adb a;
            synchronized (this) { a = adb; }
            if (a == null) return false;
            try {
                look(a);
            } catch (IOException e) {
                return false;
            }
            synchronized (this) { if (pkg.equals(id)) return true; }
            if (System.nanoTime() > end) return false;
        }
    }

    private String tryOpen(String id, String url) throws InterruptedException {
        for (int i = 0; i < 60 && !phase().equals("ready"); i++) Thread.sleep(100);
        if (!phase().equals("ready")) return "The TV isn’t answering.";
        if (!os.awake()) {
            power(true);
            if (!os.awake()) return "The TV didn’t turn on.";
            Thread.sleep(1500);
        }
        boolean was = inFront(id, 0);
        if (SAFE_LINK.matcher(url).matches()) {
            String go = view(url, id) + (id.startsWith("com.netflix") ? " --es source 30" : "");
            go = go.replace(" 2>&1 --es source 30", " --es source 30 2>&1");
            String said = run(go);
            if (!said.contains("Error") && inFront(id, 8000)) {
                // "Who's watching?" swallows the show on a cold start, so ask again once a profile is picked.
                if (!was) synchronized (this) {
                    again = go;
                    againUntil = System.nanoTime() + 25_000_000_000L;
                }
                return "";
            }
        }
        String door = os.door(id);
        if (door.matches("[\\w.$/]+")) {
            run("am start -n '" + door + "' 2>&1");
            if (inFront(id, 8000)) return "";
        }
        return os.label(id) + " didn’t open. Try it from the TV’s home screen.";
    }
}
