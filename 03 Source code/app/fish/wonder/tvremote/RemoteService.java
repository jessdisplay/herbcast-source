package fish.wonder.tvremote;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/** Keeps the remote running while other apps are on screen. */
public final class RemoteService extends Service {
    private static final String CHANNEL = "remote";
    private static volatile Web web;
    private static volatile String trouble = "";
    private WifiManager.MulticastLock lock;
    private WifiManager.WifiLock wifi;
    private PowerManager.WakeLock awake;

    static void start(Context c) {
        Intent i = new Intent(c, RemoteService.class);
        try { // startForegroundService, from Android 8
            Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
        } catch (ReflectiveOperationException e) {
            Log.w("TVRemote", "start", e);
        }
    }

    /** What stands between the phones and the TV right now. */
    static String phase() {
        Web w = web;
        return w == null ? "connecting" : w.tv.phase();
    }

    /** Why the remote could not start, or an empty string. */
    static String trouble() { return trouble; }

    static void ask() {
        Web w = web;
        if (w != null) w.tv.startPairing();
    }

    @Override public void onCreate() {
        super.onCreate();
        startForeground(1, note());
        WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (w != null) {
            lock = w.createMulticastLock("tvremote");
            lock.acquire();
            wifi = w.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tvremote");
            wifi.acquire();
        }
        // With the screen off, keep listening, or a phone could never turn the TV on.
        awake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tvremote:listen");
        awake.acquire();
        final Context app = getApplicationContext();
        new Thread("start") {
            @Override public void run() {
                synchronized (RemoteService.class) {
                    for (int tries = 0; web == null; tries++) try {
                        if (tries > 0) Thread.sleep(3000);
                        final Platform os = new AndroidPlatform(app);
                        web = Web.start(os);
                        Web.go(os, "network", new Web.Work() {
                            public void run() throws Exception { new KeepAlive(os, new WifiRadio(app)).runForever(15000, 3000); }
                        });
                        Web.always(os, "night", true, new Web.Work() {
                            public void run() throws Exception {
                                WifiRadio radio = new WifiRadio(app);
                                for (Night n = new Night(os.dir()); ; Thread.sleep(Night.BEAT)) {
                                    boolean on = os.awake();
                                    n.look(System.currentTimeMillis(), SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(), on, on || radio.reaches());
                                }
                            }
                        });
                        Web.always(os, "guard", true, new Web.Work() { public void run() throws Exception { guard(os); } });
                        trouble = "";
                    } catch (Throwable e) { // say so on the TV instead of failing in silence
                        Log.e("TVRemote", "could not start", e);
                        trouble = String.valueOf(e);
                    }
                }
            }
        }.start();
    }

    /** If phones can't get in for two minutes, ends the app. The button helper then starts it afresh. */
    private static void guard(Platform os) throws InterruptedException {
        for (int misses = 0; misses < 4; ) {
            Thread.sleep(30000);
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + Web.PORT + "/hello").openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                misses = c.getResponseCode() == 200 ? 0 : misses + 1;
                c.disconnect();
            } catch (java.io.IOException e) {
                misses++;
            }
        }
        os.log("not answering phones, starting afresh", null);
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private Notification note() {
        Notification.Builder b;
        try { // notification channels, from Android 8
            Class<?> channel = Class.forName("android.app.NotificationChannel");
            Object c = channel.getConstructor(String.class, CharSequence.class, int.class).newInstance(CHANNEL, "Herbcast", 2);
            NotificationManager m = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationManager.class.getMethod("createNotificationChannel", channel).invoke(m, c);
            b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, CHANNEL);
        } catch (ReflectiveOperationException e) {
            b = new Notification.Builder(this);
        }
        return b.setSmallIcon(R.drawable.note).setContentTitle("Herbcast is ready").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        startForeground(1, note()); // Android expects this after every start, not only the first
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onDestroy() {
        if (lock != null && lock.isHeld()) lock.release();
        if (wifi != null && wifi.isHeld()) wifi.release();
        if (awake != null && awake.isHeld()) awake.release();
        super.onDestroy();
    }
}
