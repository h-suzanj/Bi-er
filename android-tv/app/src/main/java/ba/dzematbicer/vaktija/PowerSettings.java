package ba.dzematbicer.vaktija;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * Postavke napajanja TV-a: nikad ne gasi ekran, nikad ne pali čuvar ekrana, nikad se ne gasi sam
 * (ni nakon 4 sata bez daljinskog – evropsko "automatsko stanje mirovanja").
 *
 * Android ovo dozvoljava samo aplikaciji koja ima dozvolu WRITE_SECURE_SETTINGS. Nju je moguće dati
 * samo jednom s računara (adb, vidi README / podesi-tv.bat). Bez nje vaktija i dalje drži ekran
 * upaljenim dok je otvorena, ali TV-ov tajmer od 4 sata je može ugasiti.
 *
 * Postavke se ponovo upisuju pri svakom pokretanju i svaki sat, ako ih TV (npr. ažuriranje) vrati.
 */
final class PowerSettings {
    static final String PERMISSION = "android.permission.WRITE_SECURE_SETTINGS";

    static boolean allowed(Context c) {
        return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Upiši postavke. Vraća opis za prikaz u meniju. */
    static String apply(Context c) {
        if (!allowed(c)) return null;
        ContentResolver r = c.getContentResolver();
        StringBuilder ok = new StringBuilder();

        // Automatsko gašenje nakon X sati bez daljinskog (Android 11+, "attentive timeout"): -1 = nikad
        if (secure(r, "attentive_timeout", -1)) ok.append("• automatsko gašenje (4 h bez daljinskog): isključeno\n");
        // "Uspavaj uređaj" / "Ušteda energije – isključi ekran nakon": -1 = nikad
        if (secure(r, "sleep_timeout", -1)) ok.append("• uspavljivanje TV-a: nikad\n");
        // Čuvar ekrana (Ambient mode / screensaver)
        boolean ss = secure(r, "screensaver_enabled", 0);
        secure(r, "screensaver_activate_on_sleep", 0);
        secure(r, "screensaver_activate_on_dock", 0);
        if (ss) ok.append("• čuvar ekrana: isključen\n");
        // Dok vaktija noću gasi TV (rezervni način), ne vraćaj "nikad ne gasi ekran"
        if (NightPower.fallbackActive(c)) return ok.toString();
        // Gašenje ekrana nakon neaktivnosti: najduže moguće
        try {
            if (Settings.System.putInt(r, Settings.System.SCREEN_OFF_TIMEOUT, Integer.MAX_VALUE))
                ok.append("• gašenje ekrana: nikad\n");
        } catch (Exception ignored) { }
        // Ekran uvijek upaljen dok je uređaj na struji (1 struja | 2 USB | 4 bežično)
        try {
            if (Settings.Global.putInt(r, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 7))
                ok.append("• ekran uvijek upaljen na struji: da\n");
        } catch (Exception ignored) { }
        return ok.toString();
    }

    private static boolean secure(ContentResolver r, String key, int value) {
        try { return Settings.Secure.putInt(r, key, value); } catch (Exception e) { return false; }
    }
}
