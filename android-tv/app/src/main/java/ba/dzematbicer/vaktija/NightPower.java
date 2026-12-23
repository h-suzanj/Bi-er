package ba.dzematbicer.vaktija;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * Gašenje TV-a noću i paljenje ujutro.
 *
 * Gašenje: "uspavaj" TV kao tipkom za gašenje (DevicePolicyManager.lockNow, dozvola s računara),
 *          a ako te dozvole nema – kratko vrijeme gašenja ekrana (10 s) dok traje noć.
 * Paljenje: zakazani alarm (radi i dok TV spava) probudi ekran i otvori vaktiju.
 *           Tri pokušaja: u zadano vrijeme, +5 i +10 minuta.
 */
final class NightPower {
    private static final String PREF_WAKE_AT = "noc_wake_at";        // planirano buđenje (ms)
    private static final String PREF_SLEEPING = "noc_sleeping";      // TV je uspavan od vaktije
    private static final String PREF_FALLBACK = "noc_fallback";      // gašenje preko kratkog vremena ekrana
    private static final String PREF_OLD_TIMEOUT = "noc_old_timeout";
    private static final int[] RETRY_MIN = {0, 5, 10};

    static ComponentName admin(Context c) { return new ComponentName(c, Admin.class); }

    static boolean adminActive(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(admin(c));
    }

    static boolean screenOn(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    static long wakeAt(Context c) { return MainActivity.prefs(c).getLong(PREF_WAKE_AT, 0); }
    static boolean sleeping(Context c) { return MainActivity.prefs(c).getBoolean(PREF_SLEEPING, false); }

    /** Zakaži buđenje (tri pokušaja). */
    static void scheduleWake(Context c, long at) {
        MainActivity.prefs(c).edit().putLong(PREF_WAKE_AT, at).apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (int i = 0; i < RETRY_MIN.length; i++) {
            long t = at + RETRY_MIN[i] * 60_000L;
            PendingIntent pi = wakePi(c, i);
            PendingIntent show = PendingIntent.getActivity(c, 100 + i, new Intent(c, MainActivity.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            try {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, show), pi);
            } catch (SecurityException e) {
                // bez dozvole za tačne alarme: barem približno
                if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
                else am.set(AlarmManager.RTC_WAKEUP, t, pi);
            }
        }
    }

    static void cancelWake(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) for (int i = 0; i < RETRY_MIN.length; i++) am.cancel(wakePi(c, i));
        MainActivity.prefs(c).edit().remove(PREF_WAKE_AT).apply();
    }

    private static PendingIntent wakePi(Context c, int i) {
        return PendingIntent.getBroadcast(c, 10 + i, new Intent(c, WakeReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Uspavaj TV sada. Vraća opis načina (za poruku). */
    static String sleepNow(Context c) {
        MainActivity.prefs(c).edit().putBoolean(PREF_SLEEPING, true).apply();
        if (adminActive(c)) {
            try {
                ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).lockNow();
                return "admin";
            } catch (Exception ignored) { }
        }
        // Rezervni način: ekran se ugasi sam nakon 10 s (dok traje noć)
        if (PowerSettings.allowed(c)) {
            try {
                SharedPreferences p = MainActivity.prefs(c);
                if (!p.getBoolean(PREF_FALLBACK, false)) {
                    p.edit().putBoolean(PREF_FALLBACK, true)
                            .putInt(PREF_OLD_TIMEOUT, Settings.System.getInt(c.getContentResolver(),
                                    Settings.System.SCREEN_OFF_TIMEOUT, Integer.MAX_VALUE)).apply();
                }
                Settings.Global.putInt(c.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0);
                Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 10_000);
                return "timeout";
            } catch (Exception ignored) { }
        }
        MainActivity.prefs(c).edit().putBoolean(PREF_SLEEPING, false).apply();
        return null;
    }

    /** Probudi ekran i otvori vaktiju. */
    static void wakeUp(Context c, String why) {
        restore(c);
        if (!screenOn(c)) {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            try {
                @SuppressWarnings("deprecation")
                PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.FULL_WAKE_LOCK
                        | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "vaktija:budjenje");
                wl.acquire(15_000);
            } catch (Exception ignored) { }
        }
        MainActivity.launch(c);
    }

    /** Vrati normalne postavke (ekran uvijek upaljen). */
    static void restore(Context c) {
        SharedPreferences p = MainActivity.prefs(c);
        p.edit().putBoolean(PREF_SLEEPING, false).apply();
        if (p.getBoolean(PREF_FALLBACK, false)) {
            p.edit().remove(PREF_FALLBACK).apply();
            PowerSettings.apply(c);      // vraća vrijeme gašenja ekrana na "nikad" i "uvijek upaljen"
        }
    }

    /** Dok traje rezervno noćno gašenje, PowerSettings ne smije vratiti "uvijek upaljen". */
    static boolean fallbackActive(Context c) { return MainActivity.prefs(c).getBoolean(PREF_FALLBACK, false); }
}
