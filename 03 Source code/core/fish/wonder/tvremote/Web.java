package fish.wonder.tvremote;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import org.json.JSONArray;
import org.json.JSONObject;

/** Serves the remote to phones on the Wi-Fi and passes their taps to the TV. */
final class Web implements Tv.Listener {
    static final int PORT = 8377;

    private final Platform os;
    final Tv tv;
    private final Set<Client> clients = ConcurrentHashMap.newKeySet();
    private final Semaphore room = new Semaphore(60);
    private final Map<String, byte[]> banners = new LinkedHashMap<>();
    private final Feed feed;
    private final Updater updater;
    private final Recorder recorder;
    private volatile byte[] picture;
    private volatile String asking = "";
    private ServerSocket server;

    Web(Platform os, Tv tv) {
        this.os = os;
        this.tv = tv;
        tv.listener = this;
        updater = new Updater(os, tv);
        recorder = new Recorder(os, tv);
        feed = new Feed(os, new Runnable() { public void run() { changed(); } });
    }

    interface Work { void run() throws Exception; }

    static void go(final Platform os, String name, final Work w) {
        start(name, new Runnable() {
            public void run() {
                try {
                    w.run();
                } catch (Throwable e) { // even running out of memory must not take the remote down
                    os.log(Thread.currentThread().getName(), e);
                }
            }
        });
    }

    /** For work that never ends: if it does, it starts again. */
    static void always(final Platform os, final String name, final boolean gentle, final Work w) {
        start(name, new Runnable() {
            public void run() {
                if (gentle) Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
                while (true) {
                    try {
                        w.run();
                    } catch (Throwable e) {
                        os.log(name + " stopped, starting it again", e);
                    }
                    try {
                        Thread.sleep(gentle ? 30000 : 1000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        });
    }

    private static void start(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    /** Starts everything: the TV connection, the network name and the web page. */
    static Web start(final Platform os) throws Exception {
        final Tv tv = new Tv(os);
        final Web web = new Web(os, tv);
        web.server = new ServerSocket();
        web.server.setReuseAddress(true);
        web.server.bind(new InetSocketAddress(PORT));
        always(os, "tv", false, new Work() { public void run() throws Exception { tv.runForever(); } });
        always(os, "buttons", false, new Work() { public void run() throws Exception { tv.pressForever(); } });
        always(os, "channels", true, new Work() { public void run() throws Exception { Checker.runForever(os, tv); } });
        always(os, "youtube", true, new Work() { public void run() throws Exception { Checker.youtubeForever(os, tv); } });
        always(os, "guide", true, new Work() { public void run() throws Exception { Guide.runForever(os, tv); } });
        always(os, "timers", false, new Work() { public void run() throws Exception { web.recorder.runForever(); } });
        always(os, "playlists", true, new Work() { public void run() throws Exception { Playlists.runForever(os, tv); } });
        always(os, "feed", true, new Work() { public void run() throws Exception { web.feed.keepFresh(); } });
        always(os, "name", false, new Work() { public void run() { Net.answerForever(os); } });
        always(os, "web", false, new Work() { public void run() throws Exception { web.accept(); } });
        return web;
    }

    private void accept() throws Exception {
        if (server.isClosed()) {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(PORT));
        }
        while (true) {
            final Socket s = server.accept();
            if (!room.tryAcquire()) {
                s.close();
                continue;
            }
            go(os, "phone", new Work() {
                public void run() throws Exception {
                    try {
                        s.setSoTimeout(10000);
                        s.setTcpNoDelay(true);
                        serve(s);
                    } catch (IOException ignored) {
                        // the phone went away
                    } finally {
                        room.release();
                        s.close();
                    }
                }
            });
        }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new EOFException();
            if (c != '\r') o.write(c);
            if (o.size() > 8000) throw new IOException("line too long");
        }
        return new String(o.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private void serve(Socket s) throws Exception {
        InputStream in = new BufferedInputStream(s.getInputStream());
        OutputStream out = s.getOutputStream();
        String[] req = line(in).split(" ");
        Map<String, String> h = new HashMap<>();
        for (String l; !(l = line(in)).isEmpty(); ) {
            int i = l.indexOf(':');
            if (i > 0 && h.size() < 100) h.put(l.substring(0, i).trim().toLowerCase(Locale.ROOT), l.substring(i + 1).trim());
        }
        if (req.length != 3 || !req[0].equals("GET")) { reply(out, 405, "text/plain", "no", new byte[0]); return; }
        if (!sameSite(h)) { reply(out, 403, "text/plain", "no", "not from here".getBytes(StandardCharsets.UTF_8)); return; }
        String path = req[1].split("\\?")[0];
        if (path.equals("/ws")) {
            socket(s, in, out, h, req[1].equals("/ws?tv") && s.getInetAddress().isLoopbackAddress());
        } else if (path.equals("/hello")) {
            reply(out, 200, "text/plain", "no-store", new byte[] {'1'});
        } else if (path.startsWith("/banner/")) {
            byte[] b = banner(path.substring(8));
            if (b == null) reply(out, 404, "text/plain", "no-store", new byte[0]);
            else reply(out, 200, "image/png", "max-age=3600", b);
        } else if (path.equals("/feed.json")) {
            reply(out, 200, "application/json", "no-cache", feed.body());
        } else if (path.equals("/search")) {
            String q = req[1].contains("?q=") ? java.net.URLDecoder.decode(req[1].substring(req[1].indexOf("?q=") + 3), "UTF-8") : "";
            reply(out, 200, "application/json", "max-age=600", feed.search(q.length() > 80 ? q.substring(0, 80) : q));
        } else if (path.matches("/(poster|wide)/\\d{1,9}")) {
            int id = Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
            byte[] b = path.startsWith("/p") ? feed.poster(id) : feed.wide(id);
            if (b == null) reply(out, 404, "text/plain", "max-age=600", new byte[0]);
            else reply(out, 200, "image/jpeg", "max-age=604800", b);
        } else if (path.equals("/") || path.equals("/index.html")) {
            reply(out, 200, "text/html; charset=utf-8", "no-cache", os.asset("index.html"));
        } else if (path.equals("/tv.html")) {
            reply(out, 200, "text/html; charset=utf-8", "no-cache", os.asset("tv.html"));
        } else if (path.matches("/jesse\\.webp")) {
            reply(out, 200, "image/webp", "max-age=604800", os.asset(path.substring(1)));
        } else if (path.equals("/icon.png")) {
            reply(out, 200, "image/png", "max-age=86400", os.asset("icon.png"));
        } else if (path.equals("/guide.json")) {
            reply(out, 200, "application/json", "no-cache", Guide.shown(os.dir(), System.currentTimeMillis()));
        } else if (path.equals("/recordings.json")) {
            reply(out, 200, "application/json", "no-cache", recorder.shown());
        } else if (path.matches("/rec/[a-z0-9]+/[a-z0-9]+\\.[a-z0-9]+")) {
            String[] w = path.split("/");
            Object f = recorder.file(w[2], w[3]);
            if (f == null) reply(out, 404, "text/plain", "no-store", new byte[0]);
            else if (f instanceof byte[]) reply(out, 200, "application/vnd.apple.mpegurl", "no-store", (byte[]) f);
            else reply(out, 200, w[3].endsWith(".ts") ? "video/mp2t" : w[3].endsWith(".aac") ? "audio/aac" : "video/mp4", "no-store", java.nio.file.Files.readAllBytes(((java.io.File) f).toPath()));
        } else if (path.equals("/channels.json")) {
            reply(out, 200, "application/json", "no-cache", Channels.pageGroups(os.asset("channels.json"), os.dir()).toString().getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/manifest.json")) {
            reply(out, 200, "application/json", "no-cache", os.asset("manifest.json"));
        } else {
            reply(out, 404, "text/plain", "no-store", new byte[0]);
        }
    }

    private byte[] banner(String id) {
        boolean known = false;
        for (Platform.App a : os.apps()) known |= a.id.equals(id) && a.banner;
        if (!known) return null;
        synchronized (banners) {
            byte[] b = banners.get(id);
            if (b == null && (b = os.banner(id)) != null) banners.put(id, b);
            return b;
        }
    }

    private static void reply(OutputStream out, int code, String type, String cache, byte[] body) throws IOException {
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " No") + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
            + "\r\nCache-Control: " + cache + "\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(head.getBytes(StandardCharsets.ISO_8859_1));
        o.write(body);
        out.write(o.toByteArray());
        out.flush();
    }

    /** Keeps other websites, open in someone's browser, away from the TV. */
    static boolean sameSite(Map<String, String> h) {
        String host = String.valueOf(h.get("host")).toLowerCase(Locale.ROOT);
        String name = host.replaceAll(":\\d+$", "");
        if (!name.matches("\\d+\\.\\d+\\.\\d+\\.\\d+") && !name.equals("localhost") && !name.endsWith(".local")) return false;
        String origin = h.get("origin");
        return origin == null || origin.toLowerCase(Locale.ROOT).equals("http://" + host);
    }

    // ---- WebSocket ----

    private final class Client {
        final OutputStream out;
        final boolean screen;
        boolean dirty = true, gone, watching, picture;

        Client(OutputStream out, boolean screen) {
            this.out = out;
            this.screen = screen;
        }

        synchronized void poke() {
            dirty = true;
            notifyAll();
        }

        void send(int op, byte[] b) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            o.write(0x80 | op);
            if (b.length < 126) {
                o.write(b.length);
            } else if (b.length < 65536) {
                o.write(126);
                o.write(b.length >> 8);
                o.write(b.length);
            } else {
                o.write(127);
                for (int i = 56; i >= 0; i -= 8) o.write((int) ((long) b.length >> i));
            }
            o.write(b);
            synchronized (out) {
                out.write(o.toByteArray());
                out.flush();
            }
        }
    }

    /** Whether Herbcast itself is open on the TV. An update would close it under whoever is looking. */
    private boolean onScreen() {
        for (Client c : clients) if (c.screen) return true;
        return false;
    }

    public void changed() { for (Client c : clients) c.poke(); }

    /** Sends the live picture to whoever is looking at it, and stops the capture when nobody is. */
    private synchronized void watch(final Client c, boolean on) {
        boolean any = false;
        synchronized (c) {
            c.watching = on;
            c.picture = on && picture != null;
            c.notifyAll();
        }
        for (Client x : clients) any |= x.watching;
        if (!any) {
            os.mirror(null);
            return;
        }
        if (on && !os.mirroring()) {
            asking = "asking";
            go(os, "ask", new Work() { public void run() { tv.askForPicture(); } });
            go(os, "picture", new Work() {
                public void run() throws Exception {
                    for (int i = 0; i < 300 && c.watching && !os.mirroring(); i++) Thread.sleep(100);
                    asking = os.mirroring() ? "" : c.watching ? "refused" : "";
                    if (os.mirroring()) stream();
                    changed();
                }
            });
        } else if (on) {
            stream();
        }
        changed();
    }

    private void stream() {
        os.mirror(new Platform.Screen() {
            public void frame(byte[] jpeg) {
                picture = jpeg;
                for (Client x : clients) synchronized (x) {
                    if (!x.watching) continue;
                    x.picture = true;
                    x.notifyAll();
                }
            }
        });
    }

    private JSONObject hello() throws Exception {
        JSONArray list = new JSONArray();
        for (Platform.App a : os.apps()) list.put(new JSONObject().put("id", a.id).put("name", a.name).put("banner", a.banner));
        return new JSONObject().put("v", os.version()).put("about", os.about() + tv.helper() + (Night.text().isEmpty() ? "" : "\n" + Night.text())).put("apps", list).put("share", "http://" + Net.HOST + ":" + PORT + "/").put("qr", qr("http://" + Net.HOST + ":" + PORT + "/"));
    }

    private static String qr(String text) {
        boolean[][] m = Qr.encode(text);
        StringBuilder b = new StringBuilder("<svg viewBox=\"0 0 " + Qr.SIZE + " " + Qr.SIZE + "\"><path d=\"");
        for (int y = 0; y < Qr.SIZE; y++) for (int x = 0; x < Qr.SIZE; x++) if (m[y][x]) b.append("M" + x + " " + y + "h1v1h-1z");
        return b.append("\"/></svg>").toString();
    }

    private void socket(final Socket s, InputStream in, OutputStream out, Map<String, String> h, boolean screen) throws Exception {
        String key = h.get("sec-websocket-key");
        if (key == null || !"websocket".equalsIgnoreCase(h.get("upgrade"))) {
            reply(out, 400, "text/plain", "no-store", new byte[0]);
            return;
        }
        byte[] sum = MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1));
        out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "
            + java.util.Base64.getEncoder().encodeToString(sum) + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
        final Client c = new Client(out, screen);
        clients.add(c);
        s.setSoTimeout(40000); // the page pings every 5 seconds
        try {
            c.send(1, hello().toString().getBytes(StandardCharsets.UTF_8));
            go(os, "updates", new Work() {
                public void run() throws Exception {
                    try {
                        while (true) {
                            boolean state, frame;
                            synchronized (c) {
                                while (!c.dirty && !c.gone && !c.picture) c.wait();
                                if (c.gone) return;
                                state = c.dirty;
                                frame = c.picture;
                                c.dirty = c.picture = false;
                            }
                            if (state) c.send(1, new JSONObject().put("state", tv.state().put("feed", feed.rev()).put("asking", asking).put("guide", Guide.rev()).put("recs", recorder.rev()).put("recording", recorder.now()).put("sleepAt", recorder.sleepAt())
                                .put("live", os.mirroring())).toString().getBytes(StandardCharsets.UTF_8));
                            if (frame && picture != null) c.send(2, picture);
                        }
                    } catch (IOException e) {
                        s.close();
                    }
                }
            });
            tv.kick();
            if (!screen) {
                tv.watched();
                go(os, "update", new Work() { public void run() { if (!onScreen() && !recorder.busy()) updater.check(); } });
            }
            while (true) {
                byte[] m = message(in, c);
                if (m == null) return;
                JSONObject o;
                try {
                    o = new JSONObject(new String(m, StandardCharsets.UTF_8));
                } catch (org.json.JSONException e) {
                    continue;
                }
                command(c, o);
            }
        } finally {
            clients.remove(c);
            if (c.watching) watch(c, false);
            synchronized (c) {
                c.gone = true;
                c.notifyAll();
            }
        }
    }

    private static byte[] readFully(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        new java.io.DataInputStream(in).readFully(b);
        return b;
    }

    private static byte[] message(InputStream in, Client c) throws IOException {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        while (true) {
            byte[] h = readFully(in, 2);
            int n = h[1] & 127;
            if ((h[1] & 128) == 0 || n == 127) throw new IOException("bad frame");
            if (n == 126) {
                byte[] l = readFully(in, 2);
                n = (l[0] & 255) << 8 | l[1] & 255;
            }
            if (msg.size() + n > 65536) throw new IOException("too long");
            byte[] mask = readFully(in, 4), b = readFully(in, n);
            for (int i = 0; i < n; i++) b[i] ^= mask[i & 3];
            switch (h[0] & 15) {
                case 0:
                case 1:
                    msg.write(b);
                    if ((h[0] & 128) != 0) return msg.toByteArray();
                    break;
                case 8:
                    c.send(8, new byte[0]);
                    return null;
                case 9: c.send(10, b); break;
                case 10: break;
                default: throw new IOException("bad frame");
            }
        }
    }

    private final Map<String, Integer> counts = new LinkedHashMap<String, Integer>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Integer> e) { return size() > 100; }
    };

    /** Whether this press from this phone has already been taken. */
    private boolean seen(String phone, int n) {
        synchronized (counts) {
            Integer last = counts.get(phone);
            if (last != null && n <= last) return true;
            counts.put(phone, n);
            return false;
        }
    }

    private void command(Client c, JSONObject o) throws IOException {
        final String text = o.optString("text"), url = o.optString("url");
        int n = o.optInt("n");
        if (n > 0) {
            c.send(1, ("{\"ok\":" + n + "}").getBytes(StandardCharsets.UTF_8));
            if (seen(o.optString("c"), n)) return; // sent twice, because the first answer got lost
        }
        switch (o.optString("do")) {
            case "ping": if (!c.screen) tv.watched(); c.send(1, "{\"pong\":1}".getBytes(StandardCharsets.UTF_8)); break;
            case "key":
                long k = o.optLong("key"), d = o.optLong("dir", 3);
                if (k > 0 && k < 400 && d >= 1 && d <= 3) tv.key(k, d);
                break;
            case "text": tv.text(text); break;
            case "open": go(os, "open", new Work() { public void run() throws Exception { tv.open(text, url); } }); break;
            case "tune": if (tv.wants(text, c.screen)) go(os, "tune", new Work() { public void run() throws Exception { tv.tune(); } }); break;
            case "list": go(os, "list", new Work() { public void run() throws Exception { tv.playlist(text, true); } }); break;
            case "unlist": go(os, "unlist", new Work() { public void run() throws Exception { tv.playlist(text, false); } }); break;
            case "add": go(os, "add", new Work() { public void run() throws Exception { tv.add(text); } }); break;
            case "fav": go(os, "fav", new Work() { public void run() throws Exception {
                Channels.fav(os.dir(), text);
                tv.guideChanged();
            } }); break;
            case "sportFav": go(os, "Sport + Wildlife", new Work() { public void run() throws Exception {
                SportWildlife.set(os.dir(), text, o.optBoolean("include"));
                tv.guideChanged();
            } }); break;
            case "rec":
            case "remind":
                final boolean remind = o.optString("do").equals("remind");
                final String title = o.optString("title");
                final long start = o.optLong("start"), end = o.optLong("end");
                go(os, "rec", new Work() { public void run() throws Exception { tv.say(recorder.ask(text, title.length() > 120 ? title.substring(0, 120) : title, start, end, remind)); } });
                break;
            case "stoprec": recorder.stop(text); break;
            case "untimer": go(os, "untimer", new Work() { public void run() throws Exception { recorder.forget(text); } }); break;
            case "unrec": go(os, "unrec", new Work() { public void run() throws Exception { recorder.delete(text); } }); break;
            case "replay":
                final boolean here = c.screen;
                if (text.matches("r[a-z0-9]+") && recorder.find(text) != null) go(os, "replay", new Work() { public void run() throws Exception { tv.say(tv.show("/.PlayerActivity --es rec " + text + (here ? " --ez back true" : ""))); } });
                break;
            case "many":
                final boolean from = c.screen;
                if (text.matches("[a-z0-9]+(,[a-z0-9]+){1,3}")) go(os, "many", new Work() { public void run() throws Exception { tv.say(tv.show("/.ManyActivity --es channels " + text + (from ? " --ez back true" : ""))); } });
                break;
            case "sleep": if (text.matches("\\d{1,3}")) recorder.sleep(Integer.parseInt(text)); break;
            case "power": go(os, "power", new Work() { public void run() throws Exception { tv.power(text.equals("on")); } }); break;
            case "find": go(os, "find", new Work() { public void run() throws Exception { tv.find(text); } }); break;
            case "watch": watch(c, text.equals("on")); break;
            case "provider": go(os, "provider", new Work() { public void run() throws Exception { tv.say(tv.show("/.ProviderActivity")); } }); break;
            case "pair": tv.startPairing(); break;
            case "cancel": tv.stopPairing(); break;
            case "clear": tv.clearError(); break;
            default: break;
        }
    }
}
