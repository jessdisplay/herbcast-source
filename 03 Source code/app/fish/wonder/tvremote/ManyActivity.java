package fish.wonder.tvremote;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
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
import org.json.JSONException;
import org.json.JSONObject;

/** Up to four channels at once. The one with the ring has the sound. */
public final class ManyActivity extends Activity {
    private static volatile ManyActivity top;
    private final Handler clock = new Handler();
    private final List<Cell> cells = new ArrayList<>();
    private FrameLayout all;
    private int at;
    private boolean back, going;

    static boolean open() { return top != null; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        all = new FrameLayout(this);
        all.setBackgroundColor(0xFF000000);
        setContentView(all);
        fill(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        fill(i);
        if (going) for (Cell c : cells) c.start();
    }

    private void fill(Intent i) {
        back |= i.getBooleanExtra("back", false);
        for (Cell c : cells) c.stop();
        cells.clear();
        all.removeAllViews();
        at = 0;
        String[] ids = String.valueOf(i.getStringExtra("channels")).split(",");
        try {
            byte[] list = AndroidPlatform.read(this, "channels.json");
            for (String id : ids) {
                JSONObject c = Channels.find(list, getFilesDir(), id);
                if (c != null && c.has("url") && cells.size() < 4) cells.add(new Cell(c));
            }
        } catch (IOException | JSONException e) {
            Log.w("TVRemote", "channels", e);
        }
        if (cells.isEmpty()) {
            finish();
            return;
        }
        int W = getResources().getDisplayMetrics().widthPixels, H = getResources().getDisplayMetrics().heightPixels, gap = dp(8);
        int w = (W - gap * 3) / 2, h = w * 9 / 16, top = cells.size() < 3 ? (H - h) / 2 : (H - h * 2 - gap) / 2;
        for (int n = 0; n < cells.size(); n++) {
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(cells.size() == 1 ? W : w, cells.size() == 1 ? H : h);
            if (cells.size() > 1) {
                p.leftMargin = gap + n % 2 * (w + gap);
                p.topMargin = top + n / 2 * (h + gap);
                if (cells.size() == 3 && n == 2) p.leftMargin = (W - w) / 2;
            }
            all.addView(cells.get(n).box, p);
        }
        ring();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void ring() {
        for (int n = 0; n < cells.size(); n++) cells.get(n).chosen(n == at);
    }

    private final class Cell implements SurfaceHolder.Callback {
        final JSONObject channel;
        final FrameLayout box = new FrameLayout(ManyActivity.this);
        private final SurfaceView view = new SurfaceView(ManyActivity.this);
        private final View edge = new View(ManyActivity.this);
        private final TextView name = new TextView(ManyActivity.this), note = new TextView(ManyActivity.this);
        private MediaPlayer player;
        private boolean surface, sound;
        private String link = "";
        private int tries;

        Cell(JSONObject c) {
            channel = c;
            box.setBackgroundColor(0xFF111114);
            view.getHolder().addCallback(this);
            box.addView(view, new FrameLayout.LayoutParams(-1, -1));
            note.setTextColor(0xFFFFFFFF);
            note.setTextSize(16);
            note.setGravity(Gravity.CENTER);
            box.addView(note, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            name.setTextColor(0xFFFFFFFF);
            name.setTextSize(15);
            name.setShadowLayer(10, 0, 1, 0xFF000000);
            name.setPadding(dp(14), dp(10), dp(14), dp(10));
            box.addView(name, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
            box.addView(edge, new FrameLayout.LayoutParams(-1, -1));
        }

        void chosen(boolean yes) {
            sound = yes;
            GradientDrawable g = new GradientDrawable();
            g.setStroke(dp(yes ? 4 : 0), 0xFFFFFFFF);
            edge.setBackground(yes ? g : null);
            name.setText(channel.optString("name"));
            name.setAlpha(yes ? 1 : .7f);
            if (player != null) player.setVolume(yes ? 1 : 0, yes ? 1 : 0);
        }

        void start() {
            stop();
            if (!surface || !going) return;
            note.setText("One moment…");
            if (link.isEmpty()) { // which version to play has to be asked first
                new Thread("pick") {
                    @Override public void run() {
                        final String l = Recorder.small(channel);
                        clock.post(new Runnable() { public void run() {
                            link = l;
                            if (cells.contains(Cell.this)) Cell.this.start(); // not the thread's own
                        } });
                    }
                }.start();
                return;
            }
            final MediaPlayer p = player = new MediaPlayer();
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            p.setVolume(sound ? 1 : 0, sound ? 1 : 0);
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer x) {
                if (x != player) return;
                x.setVolume(sound ? 1 : 0, sound ? 1 : 0);
                x.start();
                note.setText("");
            } });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer x, int what, int extra) {
                Log.w("TVRemote", channel.optString("id") + " " + what + " " + extra);
                if (x == player) again();
                return true;
            } });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer x) { if (x == player) again(); } });
            try {
                p.setDisplay(view.getHolder());
                Map<String, String> h = new HashMap<>();
                if (channel.has("ua")) h.put("User-Agent", channel.optString("ua"));
                p.setDataSource(ManyActivity.this, Uri.parse(link), h);
                p.prepareAsync();
            } catch (IOException | RuntimeException e) {
                Log.w("TVRemote", channel.optString("id"), e);
                again();
            }
        }

        private void again() {
            stop();
            if (++tries <= 2) clock.postDelayed(retry, 2000L * tries);
            else note.setText(cells.size() > 1 ? channel.optString("name") + " won’t play here.\nThis TV may not manage " + cells.size() + " at once." : channel.optString("name") + " isn’t playing right now.");
        }

        private final Runnable retry = new Runnable() { public void run() { start(); } };

        void stop() {
            clock.removeCallbacks(retry);
            MediaPlayer p = player;
            player = null;
            if (p != null) p.release();
        }

        public void surfaceCreated(SurfaceHolder h) {
            surface = true;
            tries = 0;
            start();
        }

        public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }

        public void surfaceDestroyed(SurfaceHolder h) {
            surface = false;
            stop();
        }
    }

    private void go(int to) {
        if (to < 0 || to >= cells.size()) return;
        at = to;
        ring();
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (at % 2 == 1) go(at - 1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (at % 2 == 0) go(at + 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: go(at - 2); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: go(at + 2 < cells.size() ? at + 2 : at < 2 && cells.size() == 3 ? 2 : at); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: // fill the screen with this one
                if (e.getRepeatCount() == 0 && at < cells.size()) startActivity(new Intent(this, PlayerActivity.class).putExtra("channel", cells.get(at).channel.optString("id")).putExtra("back", back));
                return true;
            default: return super.onKeyDown(code, e);
        }
    }

    @Override public void onBackPressed() {
        if (back) startActivity(new Intent(this, ScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @Override protected void onStart() {
        super.onStart();
        top = this;
        going = true;
        ((AudioManager) getSystemService(Context.AUDIO_SERVICE)).requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        for (Cell c : cells) c.start();
    }

    @Override protected void onStop() {
        super.onStop();
        going = false;
        for (Cell c : cells) c.stop();
        clock.removeCallbacksAndMessages(null);
        if (top == this) top = null;
        finish();
    }
}
