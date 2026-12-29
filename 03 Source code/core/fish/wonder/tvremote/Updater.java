package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

/**
 * Fetches newer versions of this app from its public folder and installs them.
 * Android itself refuses any file that isn't signed with the same key as the app already installed.
 */
final class Updater {
    static String news = "https://api.github.com/repos/jessdisplay/herbcast-source/contents/deploy/latest.json?ref=feature/xtream-provider-support";
    static String files = "https://raw.githubusercontent.com/jessdisplay/herbcast-source/feature/xtream-provider-support/deploy/";
    static long gap = 120_000_000_000L;

    private final Platform os;
    private final Tv tv;
    private long last;
    private boolean started;
    private String failed = "";

    Updater(Platform os, Tv tv) {
        this.os = os;
        this.tv = tv;
    }

    /** Looks for a newer version and installs it. Someone opening the remote is a good moment. */
    synchronized void check() {
        if (!os.channel().isEmpty()) return; // an update would cut off what this app is playing
        long now = System.nanoTime();
        if (started && now - last < gap) return;
        started = true;
        last = now;
        try {
            byte[] b = get(news, 20000);
            if (b == null) return;
            JSONObject o = new JSONObject(new String(b, StandardCharsets.UTF_8));
            String file = o.getString("file"), sum = o.getString("sha256");
            if (o.getInt("code") <= os.version() || sum.equals(failed) || !file.matches("[\\w.-]+\\.apk")) return;
            for (int i = 0; i < 100 && !tv.phase().equals("ready"); i++) Thread.sleep(100);
            if (!tv.phase().equals("ready")) return; // nothing can be installed until the TV has said yes
            byte[] apk = get(files + file, 8 << 20);
            if (apk == null || !hex(MessageDigest.getInstance("SHA-256").digest(apk)).equalsIgnoreCase(sum)) throw new IOException("the update arrived damaged");
            tv.say("Updating Herbcast. Back in a moment.");
            String said = tv.install(apk); // on success this app is replaced before the answer comes
            if (said.contains("Success")) return;
            failed = sum;
            os.log("update " + said, null);
            tv.say("The TV didn’t take the update. " + said);
        } catch (Exception e) {
            os.log("update", e);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    private static byte[] get(String url, int most) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "TVRemote (home use)");
        c.setRequestProperty("Accept", "application/vnd.github.raw");
        try {
            int code = c.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IOException("the update folder said " + code);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) {
                    o.write(b, 0, n);
                    if (o.size() > most) throw new IOException("the update is too big");
                }
            }
            return o.toByteArray();
        } finally {
            c.disconnect();
        }
    }
}
