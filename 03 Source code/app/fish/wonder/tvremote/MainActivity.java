package fish.wonder.tvremote;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A code to scan, and whatever setting up is left. Once that is done, this goes straight on to the TV screen. */
public final class MainActivity extends Activity {
    private static final int INK = 0xFFF3F1EC, DIM = 0xFFA3A8B4;
    private final Handler clock = new Handler();
    private ImageView qr;
    private TextView url;
    private String shown = "", was = "";
    private TextView next;
    private Button flip, shield;
    private boolean asked, stay;
    private LinearLayout page;
    private long since;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        RemoteService.start(this);
        if (getIntent().getBooleanExtra("quiet", false)) { // only here to start the remote
            finish();
            return;
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setBackgroundColor(0xFF101216);
        row.setPadding(dp(56), dp(32), dp(56), dp(32));
        qr = new ImageView(this);
        qr.setBackgroundColor(Color.WHITE);
        qr.setPadding(dp(18), dp(18), dp(18), dp(18));
        row.addView(qr, new LinearLayout.LayoutParams(dp(270), dp(270)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(480), LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(52);
        row.addView(col, lp);
        TextView title = text(col, "The remote is\nin your pocket.", 34, INK, 0);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text(col, "Scan this with your iPhone camera.\nThen tap Share, and Add to Home Screen.", 18, DIM, 14);
        url = text(col, "", 18, INK, 14);
        next = text(col, "", 18, INK, 22);
        flip = button(col, "Open Developer options", new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        Intent guard = guard();
        shield = guard == null ? null : button(col, "Open Safety Guard", guard);
        page = row;
        stay = getIntent().getBooleanExtra("stay", false);
        since = System.nanoTime();
        page.setVisibility(stay ? View.VISIBLE : View.INVISIBLE);
        getWindow().getDecorView().setBackgroundColor(0xFF000000);
        show();
        setContentView(row);
    }

    private Button button(LinearLayout col, String label, final Intent to) {
        Button go = new Button(this);
        go.setText(label);
        go.setAllCaps(false);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(to);
                } catch (RuntimeException e) {
                    next.setText("Open it from the TV’s own Settings.");
                }
            }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        col.addView(go, p);
        return go;
    }

    /** One next step at a time, and none once it works. */
    private void show() {
        String bad = RemoteService.trouble(), p = bad.isEmpty() ? RemoteService.phase() : bad;
        if (!stay && p.equals("ready")) { // nothing to set up
            stay = true;
            try {
                startActivity(new Intent(this, ScreenActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                finish();
                return;
            } catch (RuntimeException e) { // then the code is still useful
                Log.w("TVRemote", "screen", e);
            }
        }
        if (page.getVisibility() != View.VISIBLE && (!p.equals("connecting") || System.nanoTime() - since > 4_000_000_000L)) page.setVisibility(View.VISIBLE);
        if (p.equals("setup") || p.equals("pairing") || p.equals("switch")) stay = true; // they need the code once it is allowed in
        if (p.equals(was)) return;
        was = p;
        boolean off = p.equals("switch"), ready = p.equals("ready");
        next.setText(!bad.isEmpty() ? "The remote could not start. " + bad : off ? "One switch first. Settings, Device Preferences, About: press OK on Build 7 times. Then Developer options: turn on USB debugging."
            : p.equals("setup") || p.equals("pairing") ? "The TV asks if it can allow USB debugging. Tick Always allow, then Allow."
            : p.equals("offline") ? "The TV isn’t letting the remote in. Your phone shows why."
            : ready && shield != null ? "Ready. To start with the TV: Safety Guard, Permission Shield, Auto Launch." : ready ? "Ready." : "");
        flip.setVisibility(off ? View.VISIBLE : View.GONE);
        if (shield != null) shield.setVisibility(ready ? View.VISIBLE : View.GONE);
        if (p.equals("setup") && !asked) {
            asked = true;
            RemoteService.ask();
        }
    }

    private Intent guard() {
        for (String id : new String[] {"com.tcl.guard", "com.tcl.tvweishi"}) {
            Intent i = AndroidPlatform.launcher(this, id);
            if (i != null) return i;
        }
        return null;
    }

    private TextView text(LinearLayout col, String s, int size, int color, int top) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(top);
        col.addView(t, p);
        return t;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private final Runnable tick = new Runnable() {
        public void run() {
            new Thread() {
                @Override public void run() {
                    final String ip = Net.ip();
                    runOnUiThread(new Runnable() { public void run() { show(ip); show(); } });
                }
            }.start();
            clock.postDelayed(this, 1500);
        }
    };

    private void show(String ip) {
        if (ip.isEmpty()) {
            url.setText("Connect the TV to your Wi-Fi first.");
            qr.setVisibility(View.INVISIBLE);
            shown = "";
            return;
        }
        if (ip.equals(shown)) return;
        shown = ip;
        // The number always works. The page then moves itself to the name.
        boolean[][] m = Qr.encode("http://" + ip + ":" + Web.PORT + "/");
        Bitmap b = Bitmap.createBitmap(Qr.SIZE, Qr.SIZE, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < Qr.SIZE; y++) for (int x = 0; x < Qr.SIZE; x++) b.setPixel(x, y, m[y][x] ? 0xFF101216 : Color.WHITE);
        BitmapDrawable d = new BitmapDrawable(getResources(), b);
        d.setFilterBitmap(false);
        qr.setImageDrawable(d);
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qr.setVisibility(View.VISIBLE);
        url.setText(ip + ":" + Web.PORT);
    }

    @Override protected void onStart() {
        super.onStart();
        asked = false;
        was = "";
        if (page != null) clock.post(tick);
    }

    @Override protected void onStop() {
        clock.removeCallbacks(tick);
        super.onStop();
    }
}
