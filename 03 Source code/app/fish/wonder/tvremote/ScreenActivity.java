package fish.wonder.tvremote;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Herbcast on the TV itself: a web page, moved around with the remote.
 * It lives in its own process, so nothing that goes wrong here can take the phones' remote with it.
 */
public final class ScreenActivity extends Activity {
    private static final String PAGE = "http://127.0.0.1:" + Web.PORT + "/tv.html";
    private final Handler clock = new Handler();
    private WebView web;
    private boolean broken, pressed, resumedOnce;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setBackgroundColor(0xFF000000);
        RemoteService.start(this);
        try {
            web = new WebView(this);
        } catch (RuntimeException e) { // a TV without a web view still has its code to scan
            Log.w("TVRemote", "no web view", e);
            phone();
            finish();
            return;
        }
        web.setBackgroundColor(0xFF000000);
        web.setFocusable(false);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @SuppressWarnings("deprecation")
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url.equals("herbcast://phone")) phone();
                return !url.equals(PAGE);
            }

            @SuppressWarnings("deprecation")
            @Override public void onReceivedError(WebView v, int code, String what, String url) {
                if (!PAGE.equals(url)) return; // only a picture
                broken = true;
                v.setVisibility(View.INVISIBLE);
                clock.removeCallbacks(again);
                clock.postDelayed(again, 1000); // the app is still starting
            }

            @Override public void onPageFinished(WebView v, String url) { if (!broken) v.setVisibility(View.VISIBLE); }

            /** The page ran out of memory. Without this, Android ends the whole process. */
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Log.w("TVRemote", "the page stopped");
                if (v == web) web = null;
                ViewGroup p = (ViewGroup) v.getParent();
                if (p != null) p.removeView(v);
                v.destroy();
                finish();
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(PAGE);
    }

    private final Runnable again = new Runnable() {
        public void run() {
            broken = false;
            if (web != null) web.loadUrl(PAGE);
        }
    };

    private final Runnable leave = new Runnable() { public void run() { finish(); } };

    /** The code to scan, for another phone. */
    private void phone() { startActivity(new Intent(this, MainActivity.class).putExtra("stay", true)); }

    private static String word(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return "up";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "down";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "left";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "right";
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A: return "ok";
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE: return "back";
            default: return "";
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        String w = word(e.getKeyCode());
        if (w.isEmpty()) return super.dispatchKeyEvent(e);
        if (w.equals("ok")) { // a press does the thing when it is let go; holding it brings up everything else
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) pressed = true;
                if (e.getRepeatCount() != 1 || !pressed) return true;
                pressed = false;
                w = "menu";
            } else {
                if (!pressed || e.getAction() != KeyEvent.ACTION_UP) return true;
                pressed = false;
            }
        } else if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        final boolean back = w.equals("back"), held = !w.equals("ok") && !w.equals("menu") && e.getRepeatCount() > 0;
        if (back && held) return true;
        if (web == null) {
            if (back) finish();
            return true;
        }
        web.evaluateJavascript("window.key?key('" + w + "'," + held + "):false", new ValueCallback<String>() {
            public void onReceiveValue(String said) {
                if (!back) return;
                clock.removeCallbacks(leave);
                if (!"true".equals(said)) finish();
            }
        });
        if (back) clock.postDelayed(leave, 1500); // Back must work even if the page has hung
        return true;
    }

    @Override protected void onStart() {
        super.onStart();
        if (web != null) web.onResume();
    }

    @Override protected void onResume() {
        super.onResume();
        // onCreate() has already started the first load. Only reload when returning
        // from the separate provider-setup activity, not during initial startup.
        if (resumedOnce && web != null) web.reload();
        resumedOnce = true;
    }

    @Override protected void onStop() {
        if (web != null) web.onPause();
        super.onStop();
    }

    @Override protected void onDestroy() {
        clock.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        web = null;
        super.onDestroy();
    }
}
