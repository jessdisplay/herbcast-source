package fish.wonder.tvremote;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Plays the free channels and the recordings on the TV. Up and down change the channel.
 * A live channel can be paused: from then on it plays from what the recorder keeps, and catches up when asked.
 */
public final class PlayerActivity extends Activity implements SurfaceHolder.Callback {
    private static volatile String now = "";
    private final Handler clock = new Handler();
    private final List<JSONObject> list = new ArrayList<>();
    private SurfaceView view;
    private TextView note;
    private Bar bar;
    private MediaPlayer player;
    private boolean surface, back;
    private int at = -1, tries, from;
    private JSONObject rec; // the recording that is playing, or null
    private boolean held, waiting; // playing live TV from what was kept; paused before there was any
    private double want = -1, aim = -1; // where to begin, and where a jump is heading, in seconds
    private boolean ready;
    private static PlayerActivity top;

    /** The channel on screen, or an empty string. */
    static String now() { return now; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        top = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(0xFF000000);
        view = new SurfaceView(this);
        view.getHolder().addCallback(this);
        f.addView(view, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        bar = new Bar(this);
        bar.setVisibility(View.GONE);
        f.addView(bar, Bar.low());
        note = text(f, 22, Gravity.CENTER);
        setContentView(f);
        tune(getIntent());
    }

    /** Reads the channels again each time, in case a playlist was added. */
    private void load() {
        list.clear();
        try {
            for (JSONObject c : Channels.all(AndroidPlatform.read(this, "channels.json"), getFilesDir())) if (c.has("url")) list.add(c);
        } catch (IOException | JSONException e) {
            Log.w("TVRemote", "channels", e);
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        tune(i);
    }

    private TextView text(FrameLayout f, int size, int where) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(0xFFFFFFFF);
        t.setShadowLayer(12, 0, 2, 0xE0000000);
        t.setGravity(Gravity.CENTER);
        int m = Math.round(48 * getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, where);
        p.setMargins(m, m, m, m);
        f.addView(t, p);
        return t;
    }

    private void tune(Intent i) {
        String id = i.getStringExtra("channel"), play = i.getStringExtra("rec");
        back |= i.getBooleanExtra("back", false);
        load();
        if (play != null) {
            JSONObject x = Recorder.me == null ? null : Recorder.me.find(play);
            if (x != null) {
                keep();
                live();
                rec = x;
                now = play;
                tries = 0;
                double left = x.optDouble("secs", 0) - x.optDouble("at", 0);
                want = x.optInt("at") > 30 && left > 60 ? x.optInt("at") : 0;
                stop();
                note.setText("One moment…");
                show(6000);
                clock.postDelayed(retry, 0);
                return;
            }
        }
        for (int n = 0; n < list.size(); n++) if (list.get(n).optString("id").equals(id)) {
            tune(n, 0);
            return;
        }
        if (at < 0) finish();
    }

    /** Waits a moment first, so that flicking past channels doesn't start each one. */
    private void tune(int n, long wait) {
        if (list.isEmpty()) return;
        keep();
        live();
        rec = null;
        at = (n + list.size()) % list.size();
        tries = 0;
        JSONObject c = list.get(at);
        now = c.optString("id");
        show(5000);
        stop();
        note.setText("One moment…");
        clock.postDelayed(retry, wait);
    }

    private void start() {
        stop();
        if (!surface || at < 0 && rec == null) return;
        ready = false;
        note.setText("One moment…");
        ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        final MediaPlayer p = player = new MediaPlayer();
        p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
        p.setDisplay(view.getHolder());
        p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer x) {
            if (x != player) return;
            ready = true;
            if (want > 0) x.seekTo((int) (want * 1000));
            want = -1;
            x.start();
            from = x.getCurrentPosition();
            clock.removeCallbacks(moving);
            clock.postDelayed(moving, 700);
            if (rec != null || held) show(5000);
        } });
        p.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() { public void onSeekComplete(MediaPlayer x) {
            if (x != player) return;
            clock.removeCallbacks(landed);
            clock.postDelayed(landed, 250);
        } });
        p.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() { public void onVideoSizeChanged(MediaPlayer x, int w, int h) { if (x == player) fit(w, h); } });
        p.setOnInfoListener(new MediaPlayer.OnInfoListener() {
            public boolean onInfo(MediaPlayer x, int what, int extra) {
                if (x != player) return true;
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                    from = x.getCurrentPosition();
                    clock.removeCallbacks(late);
                    clock.postDelayed(late, 15000);
                } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    clock.removeCallbacks(late);
                    note.setText("");
                    tries = 0;
                }
                return true;
            }
        });
        p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            public boolean onError(MediaPlayer x, int what, int extra) {
                Log.w("TVRemote", now + " " + what + " " + extra);
                if (x == player) again();
                return true;
            }
        });
        p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer x) {
            if (x != player) return;
            if (rec != null) {
                if (Recorder.me != null) Recorder.me.got(rec.optString("id"), 0);
                rec = null;
                onBackPressed();
            } else if (held) {
                live();
                start();
            } else again();
        } });
        clock.postDelayed(late, 20000);
        try {
            Map<String, String> h = new HashMap<>();
            String url = "http://127.0.0.1:" + Web.PORT + "/rec/" + (rec != null ? rec.optString("id") : Recorder.HOLD) + "/index.m3u8";
            if (rec == null && !held) {
                JSONObject c = list.get(at);
                if (c.has("ua")) h.put("User-Agent", c.optString("ua"));
                url = c.optString("url");
                if (url.equals("provider") && c.optString("id").startsWith("x")) {
                    try {
                        JSONArray saved = XtreamStore.channels(getFilesDir());
                        for (int i = 0; i < saved.length(); i++) {
                            JSONObject provider = saved.getJSONObject(i);
                            if (provider.optString("id").equals(c.optString("id"))) {
                                url = provider.optString("url");
                                break;
                            }
                        }
                    } catch (IOException | JSONException e) {
                        Log.w("TVRemote", "Could not load the saved provider stream.", e);
                    }
                }
                if (url.isEmpty() || url.equals("provider")) {
                    again();
                    return;
                }
            }
            p.setDataSource(this, Uri.parse(url), h);
            p.prepareAsync();
        } catch (IOException | RuntimeException e) {
            if (now.startsWith("x")) Log.w("TVRemote", "Provider stream could not be started.");
            else Log.w("TVRemote", now, e);
            again();
        }
    }

    private final Runnable hide = new Runnable() { public void run() { bar.setVisibility(View.GONE); } };
    private final Runnable beat = new Runnable() {
        public void run() {
            if (bar.getVisibility() != View.VISIBLE) return;
            fill();
            clock.postDelayed(this, 1000);
        }
    };

    private boolean paused() { return waiting || player != null && ready && !player.isPlaying() && pausedByUs; }

    private boolean pausedByUs, jumping;

    /** Brings up the bar, for a while or, while paused, for as long as that lasts. */
    private void show(long ms) {
        bar.setVisibility(View.VISIBLE);
        clock.removeCallbacks(hide);
        clock.removeCallbacks(beat);
        clock.post(beat);
        if (!paused()) clock.postDelayed(hide, ms);
    }

    private static String time(double secs) {
        long s = Math.max(0, Math.round(secs));
        return s < 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60) : String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    private static String clock(long t) { return new java.text.SimpleDateFormat("h:mm", java.util.Locale.ROOT).format(new java.util.Date(t)); }

    private double total() {
        if (rec != null) {
            return Math.max(rec.optDouble("secs", 0), player != null && ready ? player.getDuration() / 1000.0 : 0);
        }
        double[] h = Recorder.me == null ? null : Recorder.me.held();
        return h == null ? 0 : h[0];
    }

    private double here() { return aim >= 0 ? aim : player != null && ready ? player.getCurrentPosition() / 1000.0 : Math.max(0, want); }

    private void fill() {
        if (rec != null) {
            double t = total();
            bar.say(rec.optString("title"), (paused() ? "Paused. " : "") + rec.optString("name"));
            bar.at(t > 0 ? here() / t : 0, time(here()), t > 0 ? time(t) : "");
            return;
        }
        if (at < 0) return;
        JSONObject c = list.get(at);
        boolean taping = Recorder.me != null && Recorder.me.now().toString().contains("\"" + c.optString("id") + "\"");
        String title = c.optString("name") + (taping ? "  \u25CF Recording" : "");
        if (held || waiting) {
            double behind = Math.max(0, total() - here());
            bar.say(title, waiting || paused() ? "Paused. Press again to carry on." : "Behind live. Press right to catch up.");
            if (waiting) bar.at(-1, "", "");
            else bar.at(total() > 0 ? here() / total() : 0, "-" + time(behind), "Live");
            return;
        }
        JSONArray p = null;
        try {
            p = Guide.at(getFilesDir(), c.optString("id"), System.currentTimeMillis());
        } catch (JSONException e) {
            Log.w("TVRemote", "guide", e);
        }
        if (p == null) {
            bar.say(title, c.optString("note"));
            bar.at(-1, "", "");
        } else {
            long a = p.optLong(0), z = p.optLong(1);
            bar.say(title, p.optString(2));
            bar.at((System.currentTimeMillis() - a) / (double) (z - a), clock(a), clock(z));
        }
    }

    // ---- Pausing, and moving about ----

    private void toggle() {
        if (player == null && !waiting) {
            if (rec != null) start();
            else tune(at, 0);
            return;
        }
        if (waiting) { // carry on from where it was paused
            double[] h = Recorder.me == null ? null : Recorder.me.held();
            waiting = pausedByUs = false;
            if (h == null || h[0] < 4) {
                live();
                start();
                return;
            }
            held = true;
            want = Math.max(0, h[1] - 20); // a stream shows what happened about this long ago
            start();
            show(5000);
            return;
        }
        if (!ready) return;
        if (player.isPlaying()) {
            player.pause();
            pausedByUs = true;
            clock.removeCallbacks(late);
            if (rec == null && !held) hold();
            else keep();
        } else {
            pausedByUs = false;
            player.start();
        }
        show(5000);
    }

    /** Has the recorder keep the channel from here on. */
    private void hold() {
        final JSONObject c = list.get(at);
        waiting = true;
        pausedByUs = true;
        new Thread("hold") { @Override public void run() { if (Recorder.me != null) Recorder.me.hold(c); } }.start();
    }

    /** Back to what is on right now. */
    private void live() {
        if (!held && !waiting) return;
        held = waiting = pausedByUs = false;
        want = -1;
        new Thread("drop") { @Override public void run() { if (Recorder.me != null) Recorder.me.drop(); } }.start();
    }

    private void move(final double by) {
        if (rec == null && !held) {
            if (by > 0 || !ready && !waiting) { // already live
                show(5000);
                return;
            }
            if (!waiting) { // going back from live: get what the channel still has
                player.pause();
                hold();
                note.setText("One moment…");
            }
            clock.postDelayed(new Runnable() {
                int looks;
                public void run() {
                    double[] h = Recorder.me == null ? null : Recorder.me.held();
                    if (!waiting) return;
                    if ((h == null || h[1] < 0) && looks++ < 40) {
                        clock.postDelayed(this, 250);
                        return;
                    }
                    waiting = pausedByUs = false;
                    if (h == null || h[0] < 4) {
                        live();
                        start();
                        return;
                    }
                    held = true;
                    want = Math.max(0, h[1] - 20 + by);
                    start();
                }
            }, 250);
            return;
        }
        if (player == null || !ready) return;
        double t = total(), to = here() + by;
        if (held && to > t - 12) {
            live();
            note.setText("One moment…");
            start();
            show(4000);
            return;
        }
        aim = Math.max(0, t > 0 ? Math.min(to, t - 5) : to);
        clock.removeCallbacks(jump);
        jumping = true;
        clock.postDelayed(jump, 300); // several presses make one jump
        show(5000);
    }

    private final Runnable jump = new Runnable() { public void run() {
        jumping = false;
        if (player != null && ready && aim >= 0) player.seekTo((int) (aim * 1000));
    } };

    /** Remembers how far into a recording someone got. */
    private void keep() {
        if (rec != null && player != null && ready && Recorder.me != null) Recorder.me.got(rec.optString("id"), (int) here());
    }
    private final Runnable landed = new Runnable() { public void run() { if (!jumping) aim = -1; } };
    /** Some TVs never say that the picture has started, so look whether it moves. */
    private final Runnable moving = new Runnable() {
        public void run() {
            MediaPlayer p = player;
            if (p == null || !ready || note.length() == 0) return;
            if (p.isPlaying() && p.getCurrentPosition() > from + 700) note.setText("");
            else clock.postDelayed(this, 500);
        }
    };
    private final Runnable late = new Runnable() {
        public void run() {
            MediaPlayer p = player;
            if (pausedByUs) return;
            if (p != null && p.isPlaying() && p.getCurrentPosition() > from + 1000) note.setText(""); // it is moving: radio, or a TV that never says the picture has started
            else again();
        }
    };
    private final Runnable retry = new Runnable() { public void run() { start(); } };

    /** Streams hiccup. Try a few times before saying so. */
    private void again() {
        if ((rec != null || held) && ready && player != null) want = here(); // carry on from there
        stop();
        if (++tries <= 3) {
            clock.postDelayed(retry, 1000L * tries);
        } else if (rec != null) {
            note.setText("This recording won’t play.");
        } else if (held) {
            live();
            tries = 0;
            start();
        } else {
            note.setText(list.get(at).optString("name") + " isn’t playing right now.\nPress up or down for the next channel.");
        }
    }

    private void stop() {
        clock.removeCallbacks(late);
        clock.removeCallbacks(retry);
        MediaPlayer p = player;
        player = null;
        ready = false;
        aim = -1;
        clock.removeCallbacks(jump);
        clock.removeCallbacks(moving);
        if (p != null) p.release();
    }

    private void fit(int w, int h) {
        View all = (View) view.getParent();
        int W = all.getWidth(), H = all.getHeight();
        if (w <= 0 || h <= 0 || W == 0) return;
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) view.getLayoutParams();
        boolean wide = (long) w * H >= (long) W * h;
        p.width = wide ? W : (int) ((long) H * w / h);
        p.height = wide ? (int) ((long) W * h / w) : H;
        // Many channels are a hair off 16:9, or don't say their pixels aren't square.
        if (Math.abs((double) w / h - 16 / 9.0) < .06 || h == 576 || h == 480) {
            p.width = W;
            p.height = H;
        }
        view.setLayoutParams(p);
    }

    @Override public void onBackPressed() {
        if (back) startActivity(new Intent(this, ScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP: if (rec == null) tune(at + 1, 350); else show(5000); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN: if (rec == null) tune(at - 1, 350); else show(5000); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: move(-15); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(15); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: move(-60); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: move(60); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE: if (e.getRepeatCount() == 0) toggle(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: // the first press only asks what's on
                if (e.getRepeatCount() > 0) return true;
                if (player == null && !waiting || bar.getVisibility() == View.VISIBLE) toggle();
                else show(5000);
                return true;
            default: return super.onKeyDown(code, e);
        }
    }

    public void surfaceCreated(SurfaceHolder h) {
        surface = true;
        start();
    }

    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }

    public void surfaceDestroyed(SurfaceHolder h) {
        surface = false;
        stop();
    }

    @Override protected void onStop() {
        super.onStop();
        keep();
        live();
        stop();
        clock.removeCallbacksAndMessages(null);
        if (top == this) now = "";
        finish();
    }
}
