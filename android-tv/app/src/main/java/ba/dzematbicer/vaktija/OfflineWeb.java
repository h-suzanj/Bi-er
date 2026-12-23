package ba.dzematbicer.vaktija;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * Vaktija radi i potpuno bez interneta.
 *
 * Za fajlove stranice (vaktija.html, vaktija-kakanj.js, pozadina.svg …):
 *   1. pokuša s interneta (najnovija verzija) i sačuva kopiju na uređaju,
 *   2. bez interneta uzme zadnju sačuvanu kopiju,
 *   3. ako ni nje nema (prvo pokretanje bez interneta), uzme kopiju ugrađenu u aplikaciju.
 * Fontovi (Cairo, Amiri) su uvijek iz aplikacije, pa arapska slova izgledaju isto i bez interneta.
 *
 * Adresa stranice ostaje ista (h-suzanj.github.io), pa sve ostalo – izmjene iz aplikacije
 * Moj džemat, zapamćene postavke – radi kao i do sada.
 */
final class OfflineWeb {
    static final String BASE = "https://h-suzanj.github.io/Bi-er/";
    private static final String FONTS_PREFIX = "__tv/";       // BASE + "__tv/fonts/…" → assets/web/fonts/…
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    /** Kad internet ne radi, ne čekaj na svaki fajl – minut ne pokušavaj ponovo. */
    private static volatile long lastFail = 0;
    static void networkBack() { lastFail = 0; }

    private final Context ctx;
    private final File dir;

    OfflineWeb(Context c) {
        ctx = c.getApplicationContext();
        dir = new File(ctx.getFilesDir(), "web");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
    }

    /** Pozvano za svaki zahtjev stranice (na pozadinskoj niti). null = neka WebView radi kao inače. */
    WebResourceResponse handle(WebResourceRequest req) {
        if (!"GET".equalsIgnoreCase(req.getMethod())) return null;
        Uri u = req.getUrl();
        String url = u.toString();

        // Google Fonts → ugrađeni fontovi
        if ("fonts.googleapis.com".equals(u.getHost())) {
            return fromAsset("web/fonts/fonts.css");
        }
        if (!url.startsWith(BASE)) return null;

        String path = u.getPath();                                // "/Bi-er/vaktija.html"
        if (path == null) return null;
        path = path.startsWith("/Bi-er/") ? path.substring("/Bi-er/".length()) : "";
        if (path.isEmpty()) path = "index.html";

        if (path.startsWith(FONTS_PREFIX)) {
            String f = path.substring(FONTS_PREFIX.length());
            return safe(f.replace("fonts/", "")) ? fromAsset("web/" + f) : null;
        }
        if (!safe(path) || path.endsWith(".mp4")) return null;    // video ide normalnim putem

        // 1. internet
        byte[] fresh = null;
        if (System.currentTimeMillis() - lastFail > 60_000) {
            fresh = download(url, req.getRequestHeaders());
            if (fresh == null) lastFail = System.currentTimeMillis();
        }
        if (fresh != null) {
            save(path, fresh);
            return response(path, new ByteArrayInputStream(fresh));
        }
        // 2. zadnja sačuvana kopija
        File saved = new File(dir, path);
        if (saved.isFile()) {
            try { return response(path, new FileInputStream(saved)); } catch (IOException ignored) { }
        }
        // 3. kopija ugrađena u aplikaciju
        return fromAsset("web/" + path);
    }

    /** Samo jednostavna imena fajlova (bez foldera i ".."). */
    private static boolean safe(String name) {
        return name.matches("[A-Za-z0-9._-]+") && !name.contains("..");
    }

    private static byte[] download(String url, Map<String, String> reqHeaders) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(10000);
            c.setUseCaches(false);
            c.setInstanceFollowRedirects(true);
            if (reqHeaders != null) {
                String ua = reqHeaders.get("User-Agent");
                if (ua != null) c.setRequestProperty("User-Agent", ua);
            }
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) return null;
                    out.write(buf, 0, n);
                }
                return total > 0 ? out.toByteArray() : null;
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void save(String path, byte[] data) {
        File tmp = new File(dir, path + ".tmp"), dst = new File(dir, path);
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(dst);
    }

    private WebResourceResponse fromAsset(String assetPath) {
        try {
            return response(assetPath, ctx.getAssets().open(assetPath));
        } catch (IOException e) {
            return null;
        }
    }

    private static WebResourceResponse response(String name, InputStream body) {
        String mime = mime(name);
        boolean text = mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("svg");
        Map<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-store");
        h.put("Access-Control-Allow-Origin", "*");
        return new WebResourceResponse(mime, text ? "UTF-8" : null, 200, "OK", h, body);
    }

    private static String mime(String n) {
        n = n.toLowerCase();
        if (n.endsWith(".html")) return "text/html";
        if (n.endsWith(".css")) return "text/css";
        if (n.endsWith(".js")) return "application/javascript";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".svg")) return "image/svg+xml";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".woff2")) return "font/woff2";
        if (n.endsWith(".webmanifest")) return "application/manifest+json";
        return "application/octet-stream";
    }
}
