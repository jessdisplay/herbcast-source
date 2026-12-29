package fish.wonder.tvremote;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Properties;

/** Keeps a record of what the TV did while its screen was off, because nobody can ask it then. */
final class Night {
    static final long BEAT = 20_000L;
    private static final long SHORT = 5 * 60_000L;
    private static volatile String text = "";

    private final File file;
    private Properties p = new Properties();

    Night(File dir) {
        file = new File(dir, "night.txt");
        try (InputStream in = new FileInputStream(file)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            p = new Properties(); // the first time
        }
        text = p.getProperty("said", "");
    }

    /** The last time the TV was off, in words, or an empty string. */
    static String text() { return text; }

    private long n(String k) {
        try {
            return Long.parseLong(p.getProperty(k, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void set(String k, long v) { p.setProperty(k, String.valueOf(v)); }

    /**
     * One look, every BEAT.
     * @param wall the time of day
     * @param up time since the TV started, its own sleep included
     * @param ran time since the TV started, its own sleep left out
     */
    void look(long wall, long up, long ran, boolean on, boolean network) {
        long seen = n("seen"), off = n("off"), froze = up - ran - (n("up") - n("ran"));
        boolean restarted = seen != 0 && up < n("up");
        if (off != 0) {
            if (restarted && n("restart") == 0) {
                set("restart", seen);
                set("restarted", wall - up);
            } else if (!restarted && froze > 60_000L) { // the whole TV stopped, this app with it
                if (n("deep") == 0) set("deep", seen);
                set("frozen", n("frozen") + froze);
            }
            if (!on && !network && n("lost") == 0) set("lost", wall);
            if (!on && !network) set("without", n("without") + BEAT);
        }
        if (!on && off == 0) {
            for (String k : new String[] {"restart", "restarted", "deep", "frozen", "lost", "without"}) p.remove(k);
            set("off", wall);
        } else if (on && off != 0) {
            if (wall - off >= SHORT) p.setProperty("said", text = say(off, wall));
            p.remove("off");
        }
        set("seen", wall);
        set("up", up);
        set("ran", ran);
        File tmp = new File(file.getPath() + ".tmp");
        try {
            try (OutputStream o = new FileOutputStream(tmp)) { p.store(o, null); }
            tmp.renameTo(file);
        } catch (IOException e) {
            // no room: the record matters less than the remote
        }
    }

    private String say(long off, long on) {
        String s = "TV off " + at(off) + ", on " + at(on) + ". ";
        if (n("restart") != 0) return s + "It shut down fully at about " + at(n("restart")) + " and started again at " + at(n("restarted")) + ".";
        if (n("deep") != 0) return s + "It went into deep sleep at about " + at(n("deep")) + " for " + span(n("frozen")) + ". No phone could reach it then.";
        if (n("without") > 60_000L) return s + "It lost the Wi-Fi at " + at(n("lost")) + ", for " + span(n("without")) + " in all.";
        return s + "Phones could reach it the whole time.";
    }

    private static String at(long t) { return new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date(t)).toLowerCase(Locale.ENGLISH); }

    private static String span(long ms) {
        long m = Math.max(1, Math.round(ms / 60_000.0));
        return m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " min";
    }
}
