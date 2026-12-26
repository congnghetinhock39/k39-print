package vn.k39.inzy909;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prints a shared link (e.g. a Viettel Post waybill). The phone opens the page itself - nothing goes
 * through another service - and each printable block of the page becomes one label.
 */
final class Link {
    private static final Pattern URL_IN_TEXT = Pattern.compile("https://\\S+");

    /** The page as CSS pixel boxes: one per waybill (.mainPrints), else the whole document. */
    private static final String MEASURE = "(function(){"
            + "var g=document.querySelectorAll('.group-btn');for(var i=0;i<g.length;i++)g[i].style.display='none';"
            + "document.body.style.visibility='visible';"
            + "var n=document.querySelectorAll('.mainPrints'),r=[];"
            + "for(var i=0;i<n.length;i++){var b=n[i].getBoundingClientRect();"
            + "r.push([b.left+scrollX,b.top+scrollY,b.width,b.height]);}"
            + "var found=r.length,words=(document.body.innerText||'').trim();"
            + "var d=document.documentElement;"
            + "if(!r.length)r.push([0,0,d.scrollWidth,d.scrollHeight]);"
            + "var wait=Array.prototype.filter.call(document.images,function(m){return !m.complete}).length;"
            + "return JSON.stringify({boxes:r,found:found,words:words.slice(0,200),width:innerWidth,height:d.scrollHeight,wait:wait});})()";

    interface Done {
        void done(Doc doc, String error);
    }

    /** The link to print, or null when the shared text is ordinary text that happens to hold one. */
    static String find(CharSequence text) {
        Matcher m = URL_IN_TEXT.matcher(text);
        if (!m.find()) return null;
        if (text.toString().trim().length() - m.group().length() >= 100) return null;
        return m.group().replaceAll("['\"<>).,;]+$", ""); // quotes or punctuation around the link
    }

    static void open(Activity a, ViewGroup holder, String url, Done done) {
        new Thread(() -> {
            try {
                // A link straight to a PDF or a picture is downloaded; a web page goes through the WebView.
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                String type = String.valueOf(c.getContentType());
                if (c.getResponseCode() >= 400) throw new java.io.IOException("máy chủ báo lỗi " + c.getResponseCode());
                if (type.startsWith("application/pdf") || type.startsWith("image/")) {
                    File file = File.createTempFile("link", ".bin", a.getCacheDir());
                    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                        byte[] buf = new byte[65536];
                        for (int n, total = 0; (n = in.read(buf)) > 0; ) {
                            if ((total += n) > 30_000_000) throw new java.io.IOException("tệp quá lớn");
                            out.write(buf, 0, n);
                        }
                    }
                    Doc doc = type.startsWith("image/")
                            ? new Doc.Images(new ArrayList<>(java.util.Collections.singletonList(file)))
                            : new Doc.Pdf(file);
                    a.runOnUiThread(() -> done.done(doc, null));
                } else {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    try (InputStream in = c.getInputStream()) {
                        byte[] buf = new byte[65536];
                        for (int n; (n = in.read(buf)) > 0; ) {
                            if (out.size() + n > 5_000_000) throw new java.io.IOException("trang quá lớn");
                            out.write(buf, 0, n);
                        }
                    }
                    String base = c.getURL().toString(); // after redirects
                    String html = out.toString("UTF-8");
                    a.runOnUiThread(() -> web(a, holder, base, html, done));
                }
            } catch (Exception e) {
                a.runOnUiThread(() -> done.done(null, "không tải được link (" + e.getMessage() + ")"));
            }
        }).start();
    }

    private static void web(Activity a, ViewGroup holder, String url, String html, Done done) {
        if (a.isFinishing() || a.isDestroyed()) return;
        Handler main = new Handler(Looper.getMainLooper());
        WebView web = new WebView(a);
        web.setLayerType(View.LAYER_TYPE_SOFTWARE, null); // lets draw() capture the whole page
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setInitialScale(212); // about 8 pixels per millimetre of the page, the printer's resolution
        holder.addView(web, 0, new android.widget.FrameLayout.LayoutParams(900, 1400)); // under the preview screen
        boolean[] over = {false};
        Runnable fail = () -> {
            if (over[0]) return;
            over[0] = true;
            holder.removeView(web);
            web.destroy();
            done.done(null, "trang không mở được, hãy kiểm tra mạng rồi chia sẻ lại");
        };
        main.postDelayed(fail, 40000);
        web.setWebViewClient(new WebViewClient() {
            private boolean started;

            @Override public void onPageFinished(WebView v, String u) {
                if (started) return;
                started = true;
                main.postDelayed(() -> measure(a, holder, web, over, 0, false, done), 800);
            }

            @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) main.post(fail);
            }
        });
        web.loadDataWithBaseURL(url, html, "text/html", "utf-8", url);
    }

    private static void measure(Activity a, ViewGroup holder, WebView web, boolean[] over, int tries, boolean sized,
            Done done) {
        if (over[0] || a.isDestroyed()) return;
        web.evaluateJavascript(MEASURE, result -> {
            try {
                JSONObject o = new JSONObject((String) new JSONTokener(result).nextValue());
                if (o.getInt("wait") > 0 && tries < 20) { // pictures (barcode, QR) still loading
                    web.postDelayed(() -> measure(a, holder, web, over, tries + 1, sized, done), 500);
                    return;
                }
                if (o.getInt("found") == 0 && o.getString("words").length() < 80) { // only a short notice
                    over[0] = true;
                    holder.removeView(web);
                    web.destroy();
                    done.done(null, "trang chỉ báo: " + o.getString("words") + ". Hãy bấm chia sẻ lại để lấy link mới.");
                    return;
                }
                // Pixels per CSS pixel, as the view really draws. The page's innerWidth grows with content wider
                // than the view (an A5 waybill), so it must not be used to work this out.
                @SuppressWarnings("deprecation")
                float scale = web.getScale();
                if (!sized) { // make the view hold the whole page, then measure again: the page is laid out anew
                    float right = 0, bottom = (float) o.getDouble("height");
                    JSONArray boxes = o.getJSONArray("boxes");
                    for (int i = 0; i < boxes.length(); i++) {
                        JSONArray b = boxes.getJSONArray(i);
                        right = Math.max(right, (float) (b.getDouble(0) + b.getDouble(2)));
                        bottom = Math.max(bottom, (float) (b.getDouble(1) + b.getDouble(3)));
                    }
                    ViewGroup.LayoutParams p = web.getLayoutParams();
                    p.width = Math.max(900, Math.min(4000, (int) Math.ceil(right * scale) + 20));
                    p.height = Math.min(20000, (int) Math.ceil(bottom * scale) + 20);
                    web.setLayoutParams(p);
                    web.postDelayed(() -> measure(a, holder, web, over, tries, true, done), 1200);
                    return;
                }
                capture(a, holder, web, over, o, scale, done);
            } catch (Exception e) {
                over[0] = true;
                done.done(null, "không đọc được trang");
            }
        });
    }

    private static void capture(Activity a, ViewGroup holder, WebView web, boolean[] over, JSONObject o,
            float scale, Done done) {
        if (over[0] || a.isDestroyed()) return;
        over[0] = true;
        try {
            JSONArray boxes = o.getJSONArray("boxes");
            List<File> files = new ArrayList<>();
            for (int i = 0; i < Math.min(boxes.length(), 100); i++) {
                JSONArray b = boxes.getJSONArray(i);
                int w = Math.max(1, Math.round((float) b.getDouble(2) * scale));
                int h = Math.max(1, Math.min(6000, Math.round((float) b.getDouble(3) * scale)));
                Bitmap bitmap = Doc.white(w, h);
                Canvas canvas = new Canvas(bitmap);
                canvas.translate(-(float) b.getDouble(0) * scale, -(float) b.getDouble(1) * scale);
                web.draw(canvas);
                File file = File.createTempFile("page", ".png", a.getCacheDir());
                try (OutputStream out = new FileOutputStream(file)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                bitmap.recycle();
                files.add(file);
            }
            Doc.Images doc = new Doc.Images(files);
            if (o.getInt("found") > 0) { // CSS pixels are 1/96 inch
                JSONArray first = boxes.getJSONArray(0);
                doc.mm = new float[]{(float) first.getDouble(2) * 25.4f / 96,
                        (float) first.getDouble(3) * 25.4f / 96};
            }
            done.done(doc, null);
        } catch (Exception | OutOfMemoryError e) {
            done.done(null, "không chụp được trang (" + e.getMessage() + ")");
        }
        holder.removeView(web);
        web.destroy();
    }
}
