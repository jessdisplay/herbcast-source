package fish.wonder.tvremote;

import android.os.SystemClock;
import android.util.Base64;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

/** The button helper. The debug bridge runs it, it presses what it is told to, and it ends when the connection does. */
public final class Shell {
    private static Object input;
    private static Method inject;

    private Shell() { }

    public static void main(String[] args) throws Exception {
        Class<?> c;
        try {
            c = Class.forName("android.hardware.input.InputManagerGlobal"); // from Android 14
        } catch (ClassNotFoundException e) {
            c = Class.forName("android.hardware.input.InputManager");
        }
        input = c.getMethod("getInstance").invoke(null);
        inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        System.out.print("ready\n");
        System.out.flush();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.US_ASCII));
        for (String l; (l = in.readLine()) != null; ) {
            try {
                String[] p = l.split(" ");
                if (p[0].equals("k")) key(Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                if (p[0].equals("p") && !pad(Integer.parseInt(p[1]), Integer.parseInt(p[2]))) key(Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                if (p[0].equals("h")) plug();
                if (p[0].equals("t")) type(new String(Base64.decode(p[1], Base64.DEFAULT), StandardCharsets.UTF_8));
            } catch (Exception e) {
                System.out.print("failed " + l + " " + e + "\n");
                System.out.flush();
            }
        }
        if (hid != null) hid.destroy(); // unplugging also lets go of anything held
        // The app went away. If the TV closed it to save memory, start it again.
        Thread.sleep(2000);
        new ProcessBuilder("am", "broadcast", "-n", "fish.wonder.tvremote/.BootReceiver", "-a", BootReceiver.AGAIN).start().waitFor();
        System.exit(0);
    }

    // ---- The pretend plug-in remote ----

    private static Process hid;
    private static InputDevice remote;
    private static volatile long heldSince;
    private static boolean tried, plugged;

    private static void say(String s) {
        System.out.print(s + "\n");
        System.out.flush();
    }

    /** Plugs it in, once. The TV takes up to a second to notice. */
    private static void plug() throws Exception {
        if (tried) return;
        tried = true;
        try {
            hid = new ProcessBuilder("hid", "-").redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
            hid.getOutputStream().write(Pad.register().getBytes(StandardCharsets.US_ASCII));
            hid.getOutputStream().flush();
            for (int i = 0; i < 25 && !plugged; i++) {
                Thread.sleep(100);
                for (int id : InputDevice.getDeviceIds()) {
                    InputDevice d = InputDevice.getDevice(id);
                    if (d != null && Pad.NAME.equals(d.getName())) {
                        remote = d;
                        plugged = true;
                    }
                }
            }
            if (plugged) {
                Thread.sleep(300);
                Thread t = new Thread(Shell::letGo);
                t.setDaemon(true);
                t.start();
            }
            say(plugged ? "pad on" : "pad off, the TV never saw it");
        } catch (Exception e) {
            say("pad off, " + e);
        }
    }

    private static boolean pad(int code, int dir) throws Exception {
        int place = Pad.place(code);
        if (place == 0) return false;
        plug();
        if (!plugged || !remote.hasKeys(code)[0]) return false; // the TV has to know this button on it
        try {
            if (dir != 2) report(place);
            if (dir == 3) Thread.sleep(15);
            long t = heldSince;
            if (dir == 2 && t != 0) Thread.sleep(Math.max(0, 650 - (SystemClock.uptimeMillis() - t))); // long enough for the TV to call it a long press
            if (dir != 1) report(0);
            return true;
        } catch (IOException e) {
            plugged = false;
            say("pad off, " + e);
            return false;
        }
    }

    /** Lets go of a button if the phone never said to, for example because it lost the Wi-Fi. */
    private static void letGo() {
        try {
            while (true) {
                Thread.sleep(500);
                long t = heldSince;
                if (t != 0 && SystemClock.uptimeMillis() - t > 10000) report(0);
            }
        } catch (Exception e) {
            // the pretend remote is gone, so nothing is held
        }
    }

    private static synchronized void report(int place) throws IOException {
        heldSince = place == 0 ? 0 : SystemClock.uptimeMillis();
        hid.getOutputStream().write(Pad.report(place).getBytes(StandardCharsets.US_ASCII));
        hid.getOutputStream().flush();
    }

    private static void send(InputEvent e) throws Exception { inject.invoke(input, e, 0); }

    private static KeyEvent event(int action, int code, int repeat, int flags) {
        long now = SystemClock.uptimeMillis();
        return new KeyEvent(now, now, action, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD);
    }

    private static void key(int code, int dir) throws Exception {
        if (dir != 2) send(event(KeyEvent.ACTION_DOWN, code, 0, 0));
        if (dir == 1) send(event(KeyEvent.ACTION_DOWN, code, 1, KeyEvent.FLAG_LONG_PRESS)); // the phone has waited long enough already
        if (dir != 1) send(event(KeyEvent.ACTION_UP, code, 0, 0));
    }

    private static void type(String s) throws Exception {
        KeyCharacterMap map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            char[] one = Character.toChars(cp);
            KeyEvent[] keys = map.getEvents(one);
            if (keys == null) send(new KeyEvent(SystemClock.uptimeMillis(), new String(one), KeyCharacterMap.VIRTUAL_KEYBOARD, 0));
            else for (KeyEvent k : keys) send(k);
        }
    }
}
