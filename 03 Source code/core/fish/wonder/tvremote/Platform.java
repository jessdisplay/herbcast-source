package fish.wonder.tvremote;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** What the remote needs from the device it runs on. */
interface Platform {
    final class App {
        final String id, name;
        final boolean banner;

        App(String id, String name, boolean banner) { this.id = id; this.name = name; this.banner = banner; }
    }

    File dir();

    /** Where recordings go: a USB drive if there is one, or else the TV itself. */
    File store();

    List<App> apps();

    /** The app's TV banner as a PNG, or null. */
    byte[] banner(String id);

    /** The name of any installed app, or an empty string. */
    String label(String id);

    boolean isHome(String id);

    /** The screen an app starts with, as package/class, or an empty string. */
    String door(String id);

    /** This app's own version number. */
    int version();

    /** Where this app itself is installed. */
    String apk();

    /** Changes the sound without the debug bridge. False for any other button. */
    boolean press(long key);

    /** How loud the TV is, from 0 to 1, or -1 when it won't say. */
    double level();

    boolean muted();

    boolean awake();

    /** The TV and this app, in one line, for finding faults. */
    String about();

    byte[] asset(String name) throws IOException;

    /** The channel this app itself is playing on the TV, or an empty string. */
    String channel();

    /** A smaller JPEG of a picture, at most this many pixels wide, or null if it can't be read. */
    byte[] shrink(byte[] picture, int width);

    /** Lights the screen without the debug bridge. */
    void wake();

    /** Receives JPEG pictures of the TV screen. */
    interface Screen { void frame(byte[] jpeg); }

    /** True once someone has allowed the live picture on the TV. */
    boolean mirroring();

    /** Sends pictures to this receiver, or stops sending when it is null. */
    void mirror(Screen s);

    void log(String s, Throwable t);
}
