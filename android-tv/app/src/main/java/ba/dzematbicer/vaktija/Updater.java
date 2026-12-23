package ba.dzematbicer.vaktija;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Samoažuriranje: provjeri https://h-suzanj.github.io/Bi-er/vaktija-tv.json (pravi ga GitHub Action),
 * i ako je tamo novija verzija, preuzmi vaktija-tv.apk i instaliraj je.
 *
 * Na Androidu 12+ instalira se bez ikakvog pitanja (aplikacija ažurira samu sebe).
 * Na starijem Androidu TV jednom pita "Instalirati?" – potvrdi se daljinskim.
 * Android sam provjerava potpis: instalira se samo APK potpisan istim ključem.
 */
final class Updater {
    static final String INFO_URL = OfflineWeb.BASE + "vaktija-tv.json";
    private static final String PREF_FAILED = "update_failed_code";
    private static final String PREF_FAILED_AT = "update_failed_at";
    private static volatile boolean running = false;

    interface Result { void done(String message); }

    /** Provjeri i ažuriraj (pokreće se na pozadinskoj niti). result može biti null. */
    static void check(Context ctx, boolean manual, Result result) {
        final Context c = ctx.getApplicationContext();
        if (running) { if (result != null) result.done("Provjera je već u toku."); return; }
        running = true;
        new Thread(() -> {
            String msg;
            try { msg = run(c, manual); }
            catch (Exception e) { msg = "Ažuriranje nije uspjelo: " + e.getMessage(); }
            finally { running = false; }
            if (result != null) result.done(msg);
        }, "vaktija-update").start();
    }

    private static String run(Context c, boolean manual) throws Exception {
        long installed = installedCode(c);
        JSONObject info = new JSONObject(new String(get(INFO_URL + "?t=" + System.currentTimeMillis(), 64 * 1024), "UTF-8"));
        long latest = info.getLong("versionCode");
        String name = info.optString("versionName", String.valueOf(latest));
        if (latest <= installed) return "Vaktija je najnovija (v" + MainActivity.versionName(c) + ").";

        SharedPreferences p = MainActivity.prefs(c);
        if (!manual && p.getLong(PREF_FAILED, -1) == latest
                && System.currentTimeMillis() - p.getLong(PREF_FAILED_AT, 0) < 24 * 3600_000L) {
            return "Ažuriranje na v" + name + " nije uspjelo – ponovni pokušaj sutra.";
        }

        String apkUrl = OfflineWeb.BASE + info.optString("apk", "vaktija-tv.apk") + "?v=" + latest;
        byte[] apk = get(apkUrl, 50 * 1024 * 1024);
        install(c, apk, latest);
        return "Instaliram novu verziju v" + name + "…";
    }

    private static void install(Context c, byte[] apk, long code) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(params);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            try (OutputStream out = s.openWrite("vaktija.apk", 0, apk.length)) {
                out.write(apk);
                s.fsync(out);
            }
            Intent i = new Intent(c, InstallResult.class).putExtra("code", code);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getBroadcast(c, id, i, flags);
            s.commit(pend.getIntentSender());
        } catch (Exception e) {
            s.abandon();
            throw e;
        } finally {
            s.close();
        }
    }

    /** Rezultat instalacije. Ako Android traži potvrdu (stariji TV), otvori ekran za potvrdu. */
    public static class InstallResult extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { c.startActivity(confirm); } catch (Exception ignored) { }
                }
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                MainActivity.prefs(c).edit()
                        .putLong(PREF_FAILED, intent.getLongExtra("code", -1))
                        .putLong(PREF_FAILED_AT, System.currentTimeMillis())
                        .apply();
            }
            // Kod uspjeha Android ponovo pokrene vaktiju (BootReceiver: MY_PACKAGE_REPLACED).
        }
    }

    @SuppressWarnings("deprecation")
    static long installedCode(Context c) {
        try {
            android.content.pm.PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? i.getLongVersionCode() : i.versionCode;
        } catch (Exception e) { return Long.MAX_VALUE; }
    }

    private static byte[] get(String url, int max) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(10000);
            con.setReadTimeout(30000);
            con.setUseCaches(false);
            int code = con.getResponseCode();
            if (code != 200) throw new Exception("server je vratio " + code);
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > max) throw new Exception("fajl je prevelik");
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } finally {
            con.disconnect();
        }
    }
}
