package fish.wonder.tvremote;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/** Opened by tvremote:// links from the phone. Being in front, it is allowed to open other apps. */
public final class OpenActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri u = getIntent().getData();
        String what = u == null ? "" : String.valueOf(u.getHost());
        try {
            if (what.equals("mirror") && !Mirror.live()) {
                if (b != null) return; // already asking
                MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                startActivityForResult(m.createScreenCaptureIntent(), 1);
                return;
            }
            if (what.equals("open") && u.getLastPathSegment() != null) open(u.getLastPathSegment(), u.getQueryParameter("u"));
            if (what.equals("search")) {
                startActivity(new Intent("android.search.action.GLOBAL_SEARCH").putExtra("query", u.getQueryParameter("q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (RuntimeException e) {
            Log.w("TVRemote", what, e);
        }
        finish();
    }

    private void open(String id, String url) {
        if (url != null && url.startsWith("https://")) {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (id.startsWith("com.netflix")) i.putExtra("source", "30");
            try {
                startActivity(i);
                return;
            } catch (RuntimeException e) { // the app doesn't take this link, so just open the app
                Log.w("TVRemote", url, e);
            }
        }
        Intent i = AndroidPlatform.launcher(this, id);
        if (i != null) startActivity(i);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result == RESULT_OK && data != null) {
            try {
                Mirror.begin(getApplicationContext(), result, data);
            } catch (RuntimeException e) {
                Log.w("TVRemote", "picture", e);
            }
        }
        finish();
    }
}
