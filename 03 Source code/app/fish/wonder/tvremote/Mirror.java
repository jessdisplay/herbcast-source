package fish.wonder.tvremote;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import java.io.ByteArrayOutputStream;

/** The live picture. Android asks once on the TV; after that it runs only while someone watches. */
final class Mirror {
    private static final int W = 640, H = 360;
    private static final long GAP = 85; // about 12 pictures a second
    private static MediaProjection projection;
    private static VirtualDisplay display;
    private static ImageReader reader;
    private static Handler worker;
    private static Platform.Screen screen;

    static synchronized boolean live() { return projection != null; }

    static synchronized void begin(Context c, int code, Intent data) {
        if (worker == null) {
            HandlerThread t = new HandlerThread("mirror");
            t.start();
            worker = new Handler(t.getLooper());
        }
        MediaProjectionManager m = (MediaProjectionManager) c.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        projection = m.getMediaProjection(code, data);
        if (projection == null) return;
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { end(); }
        }, worker);
        reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            private long last;
            private Bitmap wide;

            @Override public void onImageAvailable(ImageReader r) {
                try (Image i = r.acquireLatestImage()) {
                    Platform.Screen to;
                    synchronized (Mirror.class) { to = screen; }
                    long now = System.currentTimeMillis();
                    if (i == null || to == null || Math.abs(now - last) < GAP) return;
                    last = now;
                    Image.Plane p = i.getPlanes()[0];
                    int w = p.getRowStride() / p.getPixelStride();
                    if (wide == null || wide.getWidth() != w) wide = Bitmap.createBitmap(w, H, Bitmap.Config.ARGB_8888);
                    wide.copyPixelsFromBuffer(p.getBuffer());
                    Bitmap b = w == W ? wide : Bitmap.createBitmap(wide, 0, 0, W, H);
                    ByteArrayOutputStream o = new ByteArrayOutputStream(48000);
                    b.compress(Bitmap.CompressFormat.JPEG, 62, o);
                    if (b != wide) b.recycle();
                    to.frame(o.toByteArray());
                } catch (RuntimeException e) {
                    Log.w("TVRemote", "picture", e);
                }
            }
        }, worker);
        display = projection.createVirtualDisplay("TV Remote", W, H, 160, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            screen == null ? null : reader.getSurface(), null, worker);
    }

    static synchronized void to(Platform.Screen s) {
        boolean was = screen != null;
        screen = s;
        if (display != null && was != (s != null)) display.setSurface(s == null ? null : reader.getSurface());
    }

    private static synchronized void end() {
        if (display != null) display.release();
        if (reader != null) reader.close();
        display = null;
        reader = null;
        projection = null;
    }
}
