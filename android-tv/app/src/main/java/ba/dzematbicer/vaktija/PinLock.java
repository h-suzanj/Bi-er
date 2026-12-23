package ba.dzematbicer.vaktija;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * PIN za meni vaktije na TV-u.
 *
 * PIN se podešava u aplikaciji Moj džemat (Postavke → TV prikaz) i sprema u sabah.json kao
 *   "tv": { "pin": { "salt": "…", "hash": "sha256(salt + PIN)" } }   (null = bez PIN-a)
 * Sam PIN se nigdje ne sprema. TV preuzme otisak i zapamti ga, pa PIN radi i bez interneta.
 */
final class PinLock {
    private static final String RAW = "https://raw.githubusercontent.com/h-suzanj/Bi-er/main/sabah.json";
    private static final String PREF_SALT = "pin_salt", PREF_HASH = "pin_hash";
    private static final String PREF_FAILS = "pin_fails", PREF_LOCKED_UNTIL = "pin_locked_until";

    static boolean isSet(Context c) {
        SharedPreferences p = MainActivity.prefs(c);
        return p.getString(PREF_HASH, null) != null && p.getString(PREF_SALT, null) != null;
    }

    /** Minute do kraja zaključavanja nakon previše pogrešnih pokušaja (0 = nije zaključano). */
    static long lockedMinutes(Context c) {
        long left = MainActivity.prefs(c).getLong(PREF_LOCKED_UNTIL, 0) - System.currentTimeMillis();
        return left > 0 ? (left + 59_999) / 60_000 : 0;
    }

    /** Provjeri PIN. Nakon 5 pogrešnih pokušaja zaključa na 5 minuta. */
    static boolean check(Context c, String pin) {
        SharedPreferences p = MainActivity.prefs(c);
        if (lockedMinutes(c) > 0) return false;
        boolean ok = pin != null && sha256(p.getString(PREF_SALT, "") + pin).equalsIgnoreCase(p.getString(PREF_HASH, ""));
        if (ok) {
            p.edit().remove(PREF_FAILS).apply();
        } else {
            int fails = p.getInt(PREF_FAILS, 0) + 1;
            SharedPreferences.Editor e = p.edit().putInt(PREF_FAILS, fails);
            if (fails >= 5) e.putInt(PREF_FAILS, 0).putLong(PREF_LOCKED_UNTIL, System.currentTimeMillis() + 5 * 60_000L);
            e.apply();
        }
        return ok;
    }

    /** Preuzmi PIN (otisak) iz sabah.json na pozadinskoj niti. Bez interneta ostaje zapamćeni. */
    static void refresh(Context ctx) {
        final Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                JSONObject root = new JSONObject(download(RAW + "?t=" + System.currentTimeMillis()));
                JSONObject tv = root.optJSONObject("tv");
                JSONObject pin = tv != null ? tv.optJSONObject("pin") : null;
                SharedPreferences.Editor e = MainActivity.prefs(c).edit();
                if (pin != null && pin.optString("hash", "").length() == 64 && !pin.optString("salt", "").isEmpty()) {
                    e.putString(PREF_SALT, pin.getString("salt")).putString(PREF_HASH, pin.getString("hash"));
                } else {
                    e.remove(PREF_SALT).remove(PREF_HASH);      // PIN uklonjen u aplikaciji Moj džemat
                }
                e.apply();
            } catch (Exception ignored) {
                // nema interneta ili greška → ostaje zapamćeni PIN
            }
        }, "vaktija-pin").start();
    }

    private static String download(String url) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(8000);
            con.setReadTimeout(15000);
            con.setUseCaches(false);
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 512 * 1024) throw new Exception("prevelik fajl");
                }
                return out.toString("UTF-8");
            }
        } finally {
            con.disconnect();
        }
    }

    static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
