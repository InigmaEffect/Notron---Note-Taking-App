package app.notron.notes;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebSettings;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.getcapacitor.BridgeActivity;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // must be registered BEFORE super.onCreate so the bridge knows about it
        registerPlugin(NotronFSPlugin.class);
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().setOverScrollMode(View.OVER_SCROLL_NEVER);
            // an app should not pinch-zoom like a web page
            WebSettings ws = getBridge().getWebView().getSettings();
            ws.setSupportZoom(false);
            ws.setBuiltInZoomControls(false);
            ws.setDisplayZoomControls(false);
        }
        hideSystemBars();
        captureShare(getIntent(), false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        captureShare(intent, true);
    }

    /** Text, links and images shared from other apps (Share > Notron) are kept for the web app to pick up. */
    private void captureShare(Intent intent, boolean live) {
        try {
            if (intent == null) return;
            String act = intent.getAction();
            if (!Intent.ACTION_SEND.equals(act) && !Intent.ACTION_SEND_MULTIPLE.equals(act)) return;
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            ArrayList<Uri> uris = new ArrayList<>();
            if (Intent.ACTION_SEND.equals(act)) {
                Uri u = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (u != null) uris.add(u);
            } else {
                ArrayList<Uri> l = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (l != null) uris.addAll(l);
            }
            JSArray imgs = new JSArray();
            for (Uri u : uris) {
                JSObject o = readSharedImage(u);
                if (o != null) imgs.put(o);
            }
            if ((text == null || text.length() == 0) && imgs.length() == 0) return;
            String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
            NotronFSPlugin.pendingSubject = subject == null ? "" : subject;
            NotronFSPlugin.pendingText = text == null ? "" : text;
            NotronFSPlugin.pendingImages = imgs;
            intent.setAction(Intent.ACTION_MAIN);
            if (live && getBridge() != null && getBridge().getWebView() != null) {
                final android.webkit.WebView wv = getBridge().getWebView();
                wv.post(new Runnable() {
                    @Override
                    public void run() {
                        wv.evaluateJavascript("window.__shared&&window.__shared()", null);
                    }
                });
            }
        } catch (Exception ignored) {
        }
    }

    /** Reads a shared image, scales it down to a sane size and returns it as base64 JPEG. */
    private JSObject readSharedImage(Uri u) {
        try {
            String mime = getContentResolver().getType(u);
            if (mime == null || !mime.startsWith("image/")) return null;
            InputStream in = getContentResolver().openInputStream(u);
            BitmapFactory.Options bo = new BitmapFactory.Options();
            bo.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, bo);
            in.close();
            int max = Math.max(bo.outWidth, bo.outHeight), ss = 1;
            while (max / ss > 2400) ss *= 2;
            bo = new BitmapFactory.Options();
            bo.inSampleSize = ss;
            in = getContentResolver().openInputStream(u);
            Bitmap bm = BitmapFactory.decodeStream(in, null, bo);
            in.close();
            if (bm == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            JSObject o = new JSObject();
            o.put("name", "shared-" + System.currentTimeMillis() + ".jpg");
            o.put("mime", "image/jpeg");
            o.put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP));
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    private void hideSystemBars() {
        WindowInsetsControllerCompat controller =
            WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }
}
