package fish.wonder.tvremote;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.PowerManager;
import android.util.Log;
import android.view.KeyEvent;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class AndroidPlatform implements Platform {
    /** Shown first, in this order. Everything else on the TV follows by name. */
    private static final List<String> FIRST = Arrays.asList("com.netflix.ninja", "com.disney.disneyplus", "fish.wonder.tvremote",
        "com.amazon.amazonvideo.livingroom", "com.google.android.youtube.tv", "au.com.kayosports.tv",
        "au.com.streamotion.ares.tv", "au.com.stan.and", "com.apple.atve.androidtv.appletv", "com.wbd.stream",
        "au.net.abc.iview", "com.sbs.ondemand.tv", "com.swm.live", "au.com.mi9.jumpin.app", "com.spotify.tv.android");

    private final Context c;
    private final PackageManager pm;
    private List<App> cached;
    private long at;

    AndroidPlatform(Context c) {
        this.c = c;
        pm = c.getPackageManager();
    }

    static Intent launcher(Context c, String id) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(id);
        if (i == null) i = pm.getLaunchIntentForPackage(id);
        return i == null ? null : i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    public File dir() { return c.getFilesDir(); }

    public synchronized List<App> apps() {
        long now = System.nanoTime();
        if (cached != null && now - at < 15_000_000_000L) return cached;
        List<App> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String id = r.activityInfo.packageName;
            if (seen.add(id)) out.add(new App(id, label(id), true));
        }
        Collections.sort(out, new Comparator<App>() {
            public int compare(App a, App b) {
                int x = rank(a.id), y = rank(b.id);
                return x != y ? Integer.compare(x, y) : a.name.compareToIgnoreCase(b.name);
            }
        });
        at = now;
        return cached = out;
    }

    private static int rank(String id) {
        int i = FIRST.indexOf(id);
        return i < 0 ? FIRST.size() : i;
    }

    private Drawable art(String id) {
        try {
            Intent i = pm.getLeanbackLaunchIntentForPackage(id);
            Drawable d = i == null ? null : pm.getActivityBanner(i);
            return d != null ? d : pm.getApplicationBanner(id);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** The app's own TV banner, or its icon on a tile of the icon's colour. */
    public byte[] banner(String id) {
        Bitmap b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(b);
        Drawable d = art(id);
        if (d != null) {
            d.setBounds(0, 0, 480, 270);
            d.draw(on);
        } else {
            try {
                d = pm.getApplicationIcon(id);
            } catch (PackageManager.NameNotFoundException e) {
                b.recycle();
                return null;
            }
            Bitmap i = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 180, 180);
            d.draw(new Canvas(i));
            on.drawColor(i.getPixel(90, 14) | 0xff000000);
            on.drawBitmap(i, 150, 45, null);
            i.recycle();
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        b.recycle();
        return o.toByteArray();
    }

    public String label(String id) {
        try {
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(id, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    public boolean isHome(String id) {
        ResolveInfo r = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && id.equals(r.activityInfo.packageName);
    }

    public String door(String id) {
        Intent i = launcher(c, id);
        return i == null || i.getComponent() == null ? "" : i.getComponent().flattenToString();
    }

    public int version() {
        try {
            return pm.getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return Integer.MAX_VALUE;
        }
    }

    public String apk() { return c.getApplicationInfo().sourceDir; }

    public double level() {
        AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max <= 0 || a.isVolumeFixed() ? -1 : (double) a.getStreamVolume(AudioManager.STREAM_MUSIC) / max;
    }

    public boolean muted() { return ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).isStreamMute(AudioManager.STREAM_MUSIC); }

    /** Sound and playback work without the debug bridge. Nothing else does. */
    public boolean press(long key) {
        AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try {
            if (key == 24 || key == 25 || key == 164) {
                a.adjustStreamVolume(AudioManager.STREAM_MUSIC, key == 24 ? AudioManager.ADJUST_RAISE
                    : key == 25 ? AudioManager.ADJUST_LOWER : AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
                return true;
            }
            if (key == 85 || key == 89 || key == 90) {
                a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, (int) key));
                a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, (int) key));
                return true;
            }
        } catch (RuntimeException e) {
            log("sound", e);
        }
        return false;
    }

    public boolean awake() { return ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isInteractive(); }

    public File store() {
        File best = null;
        File[] l = c.getExternalFilesDirs(null);
        for (int i = 1; l != null && i < l.length; i++) if (l[i] != null && l[i].canWrite() && (best == null || l[i].getUsableSpace() > best.getUsableSpace())) best = l[i];
        return best == null ? c.getFilesDir() : best;
    }

    public String about() {
        String v = "";
        try {
            v = pm.getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            // it is this app
        }
        return Build.MODEL + ", Android " + Build.VERSION.RELEASE + ", app " + v;
    }

    public byte[] asset(String name) throws IOException { return read(c, name); }

    public String channel() { return PlayerActivity.now().isEmpty() && ManyActivity.open() ? "many" : PlayerActivity.now(); }

    static byte[] read(Context c, String name) throws IOException {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    public byte[] shrink(byte[] raw, int width) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        if (o.outWidth <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (o.outWidth / (o.inSampleSize * 2) >= width) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        if (b == null) return null;
        if (b.getWidth() > width) {
            Bitmap s = Bitmap.createScaledBitmap(b, width, Math.max(1, b.getHeight() * width / b.getWidth()), true);
            if (s != b) b.recycle();
            b = s;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 84, out);
        b.recycle();
        return out.toByteArray();
    }

    @SuppressWarnings("deprecation")
    public void wake() {
        try {
            PowerManager p = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            p.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "tvremote:on").acquire(3000);
        } catch (RuntimeException e) {
            log("wake", e);
        }
    }

    public boolean mirroring() { return Mirror.live(); }

    public void mirror(Screen s) { Mirror.to(s); }

    public void log(String s, Throwable t) { Log.i("TVRemote", s, t); }
}
