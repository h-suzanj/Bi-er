package ba.dzematbicer.vaktija;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.Calendar;

/**
 * Vaktija za TV: prikazuje https://h-suzanj.github.io/Bi-er/vaktija.html preko cijelog ekrana.
 *
 * - ekran se ne gasi i ne pali se čuvar ekrana dok je vaktija otvorena
 * - radi i potpuno bez interneta: stranica i fontovi su ugrađeni u aplikaciju (vidi OfflineWeb)
 * - svaku noć u 03:30 se osvježi (da preuzme izmjene stranice)
 * - tipka Nazad / Meni na daljinskom otvara meni (aplikacija se ne zatvara slučajno)
 *
 * Sav izgled i logika vaktije su na stranici, pa za izmjene vaktije ne treba nova aplikacija.
 */
public class MainActivity extends Activity {

    static final String URL = "https://h-suzanj.github.io/Bi-er/vaktija.html";
    static final String PREFS = "vaktija";
    static final String PREF_AUTOSTART = "autostart";
    static final String PREF_ASKED_OVERLAY = "asked_overlay";
    static final String PREF_PAUSED_UNTIL = "paused_until";

    private static final long RETRY_MS = 30_000;            // bez interneta: pokušaj ponovo svakih 30 s
    private static final long CACHE_RETRY_MS = 15 * 60_000; // prikazana zapamćena verzija: provjera svakih 15 min

    static boolean visible = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private boolean fromCache = false;     // prikazuje se zapamćena (offline) verzija
    private boolean failed = false;        // ni zapamćene verzije nema
    private ConnectivityManager.NetworkCallback netCallback;
    private AlertDialog menu;
    private OfflineWeb offline;

    private final Runnable retry = () -> {
        if (failed || fromCache) loadFresh();
    };
    private final Runnable power = new Runnable() {
        @Override public void run() {
            PowerSettings.apply(MainActivity.this);
            PinLock.refresh(MainActivity.this);
            handler.postDelayed(this, 3600_000L);
        }
    };
    private final Runnable updates = new Runnable() {
        @Override public void run() {
            Updater.check(MainActivity.this, false, null);
            handler.postDelayed(this, 6 * 3600_000L);      // svakih 6 sati
        }
    };
    private final Runnable nightly = new Runnable() {
        @Override public void run() {
            loadFresh();
            handler.postDelayed(this, msUntil(3, 30));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            w.getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        offline = new OfflineWeb(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#F1F1EF"));
        root.setKeepScreenOn(true);
        setContentView(root);
        createWebView();
        hideSystemBars();

        loadFresh();
        handler.postDelayed(nightly, msUntil(3, 30));
        handler.post(power);
        handler.postDelayed(updates, 2 * 60_000L);         // prva provjera 2 min nakon pokretanja
        watchNetwork();
        BudanService.start(this);
        PinLock.refresh(this);
        maybeAskOverlay();
    }

    private void createWebView() {
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#F1F1EF"));
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setKeepScreenOn(true);
        web.setFocusable(false);               // daljinski ne pomjera stranicu i ne prikazuje okvir fokusa

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(false);           // stranica se sama skalira na širinu ekrana
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);                    // ne povećavaj slova po postavkama TV-a (kvari raspored)
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " VaktijaTV/" + versionName(this));

        // Stranica javlja početak i kraj noćnog načina → spusti osvjetljenje ekrana (LED trake) na minimum
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void noc(boolean on) { runOnUiThread(() -> setNightBrightness(on)); }

            /** on = noćni način; kraj = kraj noći (ms); gasi = ugasiti TV noću (Moj džemat). */
            @JavascriptInterface
            public void planNoc(boolean on, double kraj, boolean gasi) {
                runOnUiThread(() -> onNight(on, (long) kraj, gasi));
            }
        }, "VaktijaTV");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                try { return offline.handle(req); } catch (Exception e) { return null; }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) onMainFrameError();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (url != null && url.startsWith("data:")) return;
                hideSystemBars();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return true;                   // ne otvaraj druge stranice unutar vaktije
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Preglednik unutar aplikacije se srušio → napravi novi i učitaj vaktiju ponovo
                root.removeView(web);
                web.destroy();
                createWebView();
                loadFresh();
                return true;
            }
        });

        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ── Gašenje TV-a noću ──
    private boolean nightOn = false, nightGasi = false;
    private final Runnable sleepRunnable = () -> {
        if (!nightOn || !nightGasi) return;
        if (NightPower.wakeAt(this) - System.currentTimeMillis() < 5 * 60_000L) return;   // jutro je blizu
        sleepNight();
    };

    private void onNight(boolean on, long kraj, boolean gasi) {
        setNightBrightness(on);
        nightOn = on;
        nightGasi = on && gasi;
        handler.removeCallbacks(sleepRunnable);
        if (!nightGasi) {
            NightPower.cancelWake(this);
            if (NightPower.sleeping(this)) { NightPower.restore(this); keepScreenOn(true); }
            return;
        }
        long budi = kraj - 3 * 60_000L;                    // 3 min ranije, za svaki slučaj
        if (budi - System.currentTimeMillis() < 10 * 60_000L) return;     // manje od 10 min do jutra – ne gasi
        SharedPreferences p = prefs(this);
        boolean vecUgasen = p.getLong("noc_kraj", 0) == kraj;
        p.edit().putLong("noc_kraj", kraj).apply();
        NightPower.scheduleWake(this, budi);
        if (vecUgasen) {
            // Noćas je TV već bio ugašen → neko ga je upalio (ili je stranica osvježena): ugasi opet za 30 min
            handler.postDelayed(sleepRunnable, 30 * 60_000L);
        } else {
            toast("Noćni način: TV se gasi za 1 minutu. Upalit će se sam u " + hhmm(budi) + ".");
            handler.postDelayed(sleepRunnable, 60_000L);
        }
    }

    private void sleepNight() {
        String nacin = NightPower.sleepNow(this);
        if ("timeout".equals(nacin)) keepScreenOn(false);  // rezervni način: pusti ekran da se ugasi sam
        if (nacin == null) toast("TV se ne može ugasiti: nedostaje dozvola (pokrenite podesi-tv.bat).");
    }

    private void keepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root.setKeepScreenOn(on);
        if (web != null) web.setKeepScreenOn(on);
    }

    /** Test iz menija: ugasi TV sada i probudi ga za 2 minute. */
    private void testSleep() {
        long budi = System.currentTimeMillis() + 2 * 60_000L;
        NightPower.scheduleWake(this, budi);
        toast("Test: TV se gasi za 5 sekundi i pali sam u " + hhmm(budi) + ". Ne dirajte daljinski.");
        handler.postDelayed(this::sleepNight, 5000);
    }

    private static String hhmm(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    /** Noćni način: osvjetljenje ekrana na minimum (0) ili nazad na postavku TV-a (-1). */
    private void setNightBrightness(boolean on) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = on ? 0f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }

    /** Učitaj vaktiju s interneta (normalan način). */
    private void loadFresh() {
        handler.removeCallbacks(retry);
        fromCache = false;
        failed = false;
        web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
        web.loadUrl(URL);
    }

    private void onMainFrameError() {
        handler.removeCallbacks(retry);
        if (!fromCache && !failed) {
            // Nema interneta → prikaži zadnju zapamćenu verziju stranice
            fromCache = true;
            web.getSettings().setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
            web.loadUrl(URL);
            handler.postDelayed(retry, CACHE_RETRY_MS);
        } else {
            // Ni zapamćene verzije nema (prvo pokretanje bez interneta)
            fromCache = false;
            failed = true;
            web.loadDataWithBaseURL(null, OFFLINE_HTML, "text/html", "UTF-8", null);
            handler.postDelayed(retry, RETRY_MS);
        }
    }

    private void watchNetwork() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        netCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                OfflineWeb.networkBack();
                handler.postDelayed(() -> { if (failed || fromCache) loadFresh(); }, 3000);
            }
        };
        try { cm.registerDefaultNetworkCallback(netCallback); } catch (Exception ignored) { netCallback = null; }
    }

    private void hideSystemBars() {
        View d = getWindow().getDecorView();
        d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        prefs(this).edit().remove(PREF_PAUSED_UNTIL).apply();
        web.onResume();
        web.resumeTimers();
        hideSystemBars();
        if (NightPower.sleeping(this)) {
            // TV je bio uspavan i sada je upaljen (jutro, test ili daljinski)
            NightPower.restore(this);
            keepScreenOn(true);
            if (nightOn && nightGasi && System.currentTimeMillis() < NightPower.wakeAt(this) - 60_000L) {
                handler.removeCallbacks(sleepRunnable);
                handler.postDelayed(sleepRunnable, 30 * 60_000L);   // upaljen daljinskim usred noći
            }
        }
    }

    @Override
    protected void onPause() {
        visible = false;
        super.onPause();
        // Stranica nastavlja raditi i u pozadini (sat, podaci) – ne pauziramo WebView.
    }

    @Override
    protected void onDestroy() {
        visible = false;
        handler.removeCallbacksAndMessages(null);
        if (netCallback != null) {
            try {
                ((ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE))
                        .unregisterNetworkCallback(netCallback);
            } catch (Exception ignored) { }
        }
        if (menu != null) menu.dismiss();
        if (pinDialog != null) pinDialog.dismiss();
        if (web != null) { root.removeView(web); web.destroy(); }
        super.onDestroy();
    }

    // ── Daljinski: Nazad / Meni / dugi pritisak na OK → meni ──
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean menuKey = k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_MENU
                || k == KeyEvent.KEYCODE_SETTINGS || k == KeyEvent.KEYCODE_INFO;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (menuKey || ok) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (menuKey || e.getEventTime() - e.getDownTime() > 800) showMenu();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return true;                       // strelice ne rade ništa na vaktiji
        }
        return super.dispatchKeyEvent(e);
    }

    private AlertDialog pinDialog;

    /** Meni je zaštićen PIN-om ako je PIN podešen u aplikaciji Moj džemat. */
    private void showMenu() {
        if ((menu != null && menu.isShowing()) || (pinDialog != null && pinDialog.isShowing())) return;
        PinLock.refresh(this);
        if (!PinLock.isSet(this)) { showMenuUnlocked(); return; }
        long locked = PinLock.lockedMinutes(this);
        if (locked > 0) { toast("Previše pogrešnih pokušaja. Pokušajte ponovo za " + locked + " min."); return; }

        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        in.setFilters(new InputFilter[]{ new InputFilter.LengthFilter(8) });
        in.setGravity(Gravity.CENTER);
        in.setTextSize(28);
        in.setHint("••••");
        final Runnable submit = () -> {
            String pin = in.getText().toString();
            if (pinDialog != null) pinDialog.dismiss();
            if (PinLock.check(this, pin)) showMenuUnlocked();
            else {
                long l = PinLock.lockedMinutes(this);
                toast(l > 0 ? "Pogrešan PIN. Meni je zaključan " + l + " min." : "Pogrešan PIN.");
            }
        };
        in.setOnEditorActionListener((v, actionId, ev) -> { submit.run(); return true; });
        FrameLayout box = new FrameLayout(this);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(in);
        pinDialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("PIN za meni vaktije")
                .setMessage("Unesite PIN (brojevima na daljinskom).")
                .setView(box)
                .setPositiveButton("Otvori", (d, w) -> submit.run())
                .setNegativeButton("Odustani", null)
                .setOnDismissListener(d -> hideSystemBars())
                .create();
        pinDialog.show();
        in.requestFocus();
    }

    private void showMenuUnlocked() {
        if (menu != null && menu.isShowing()) return;
        final boolean auto = prefs(this).getBoolean(PREF_AUTOSTART, true);
        final boolean home = isHomeEnabled();
        final String[] items = {
                "Osvježi vaktiju",
                (auto ? "✓ " : "✗ ") + "Vrati vaktiju na ekran nakon uključivanja TV-a",
                (home ? "✓ " : "✗ ") + "Vaktija kao početni ekran (tipka Home)",
                "Dozvoli samostalno pokretanje (postavka Androida)",
                (PowerSettings.allowed(this) ? "✓ " : "✗ ") + "TV se nikad ne gasi (napajanje i čuvar ekrana)",
                "Test: ugasi TV na 2 minute (provjera noćnog gašenja)",
                "Provjeri ima li nova verzija aplikacije",
                "Postavke TV-a",
                "Android postavke (O uređaju, programer, aplikacije)",
                "Izađi iz vaktije (na 2 sata)",
                "Nazad na vaktiju"
        };
        menu = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Vaktija – Džemat Bičer  (v" + versionName(this) + ")")
                .setItems(items, (dlg, which) -> {
                    switch (which) {
                        case 0: loadFresh(); toast("Osvježavam…"); break;
                        case 1:
                            prefs(this).edit().putBoolean(PREF_AUTOSTART, !auto).apply();
                            if (auto) stopService(new Intent(this, BudanService.class)); else BudanService.start(this);
                            toast(!auto ? "Vaktija će se sama vraćati na ekran." : "Vaktija se neće sama vraćati na ekran.");
                            break;
                        case 2: setHomeEnabled(!home); break;
                        case 3: openOverlaySettings(true); break;
                        case 4: showPower(); break;
                        case 5: testSleep(); break;
                        case 6:
                            toast("Provjeravam…");
                            Updater.check(this, true, m -> runOnUiThread(() -> toast(m)));
                            break;
                        case 7: open(new Intent(Settings.ACTION_SETTINGS)); break;
                        case 8: androidSettingsMenu(); break;
                        case 9: exitForAWhile(); break;
                        default: break;
                    }
                })
                .setOnDismissListener(d -> hideSystemBars())
                .create();
        menu.show();
    }

    private void showPower() {
        String done = PowerSettings.apply(this);
        String msg;
        if (done != null) {
            msg = "Vaktija drži ove postavke TV-a (provjerava ih svaki sat):\n\n"
                    + (done.isEmpty() ? "• ovaj TV ne dozvoljava izmjenu ovih postavki\n" : done)
                    + "\nAko TV ima i svoju posebnu eko-postavku (npr. \"Automatsko isključivanje\" u meniju slike/napajanja), "
                    + "provjerite da je isključena.";
        } else {
            msg = "Vaktija drži ekran upaljenim dok je otvorena, ali Android TV-u ne dozvoljava da sama "
                    + "isključi njegovo automatsko gašenje (npr. nakon 4 sata bez daljinskog) i čuvar ekrana.\n\n"
                    + "To se dozvoljava JEDNOM s računara (upute: android-tv/README.md, fajl podesi-tv.bat):\n\n"
                    + "adb shell pm grant " + getPackageName() + " " + PowerSettings.PERMISSION + "\n\n"
                    + "Do tada u postavkama TV-a ručno stavite: Napajanje/Ušteda energije → Nikad, "
                    + "Čuvar ekrana → Isključen, Automatsko isključivanje → Isključeno.";
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("TV se nikad ne gasi")
                .setMessage(msg)
                .setPositiveButton("U redu", null)
                .show();
    }

    /** Izlaz: vaktija se 2 sata neće sama vraćati (da se TV može koristiti), osim nakon ponovnog uključivanja. */
    private void exitForAWhile() {
        prefs(this).edit().putLong(PREF_PAUSED_UNTIL, System.currentTimeMillis() + 2 * 3600_000L).apply();
        if (isHomeEnabled()) {
            // Ako je vaktija početni ekran, otvori postavke da se ne vrti u krug
            open(new Intent(Settings.ACTION_SETTINGS));
        } else {
            moveTaskToBack(true);
        }
    }

    // ── "Vaktija kao početni ekran" ──
    private ComponentName homeAlias() { return new ComponentName(this, getPackageName() + ".HomeAlias"); }

    private static final int REQ_HOME = 71;

    private boolean isHomeEnabled() {
        boolean alias = getPackageManager().getComponentEnabledSetting(homeAlias())
                == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return alias && rm.isRoleHeld(RoleManager.ROLE_HOME);
            } catch (Exception ignored) { }
        }
        return alias;
    }

    private void setHomeEnabled(boolean on) {
        getPackageManager().setComponentEnabledSetting(homeAlias(),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        if (!on) {
            toast("Vaktija više nije početni ekran. Pritisnite Home i izaberite drugi početni ekran.");
            return;
        }
        // Android 10+: zatraži od sistema da vaktija bude zadana početna aplikacija (sistemski prozor, bez računara)
        handler.postDelayed(() -> {
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
                    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                        if (rm.isRoleHeld(RoleManager.ROLE_HOME)) { toast("Vaktija je već početni ekran."); return; }
                        startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME);
                        return;
                    }
                } catch (Exception ignored) { }
            }
            homeFallback();
        }, 700);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_HOME) return;
        if (isHomeEnabled()) toast("Vaktija je sada početni ekran.");
        else homeFallback();
    }

    /** Ako sistemski prozor ne postoji ili nije uspio: postavka "Početna aplikacija" ili uputa. */
    private void homeFallback() {
        if (open(new Intent(Settings.ACTION_HOME_SETTINGS))) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Vaktija kao početni ekran")
                .setMessage("Ovaj TV ne dozvoljava da aplikacija sama postane početni ekran.\n\n"
                        + "Pritisnite Home: ako TV pita koji početni ekran želite, izaberite \"Vaktija\" i \"Uvijek\". "
                        + "Ako ne pita, to se može podesiti s računara (podesi-tv.bat).")
                .setPositiveButton("U redu", null)
                .show();
    }

    // ── Pravi Androidovi ekrani postavki (na TV-ima gdje proizvođač ima svoj meni postavki) ──
    private void androidSettingsMenu() {
        final String[] labels = {
                "O uređaju (7× klik na Build → Opcije za programere)",
                "Opcije za programere (USB i bežično otklanjanje grešaka)",
                "Aplikacije",
                "Početna aplikacija (Home)",
                "Sve Androidove postavke"
        };
        final String[] actions = {
                Settings.ACTION_DEVICE_INFO_SETTINGS,
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                Settings.ACTION_APPLICATION_SETTINGS,
                Settings.ACTION_HOME_SETTINGS,
                Settings.ACTION_SETTINGS
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Android postavke")
                .setItems(labels, (d, w) -> {
                    if (!openAndroidScreen(actions[w])) toast("Ovaj TV nema taj ekran.");
                })
                .show();
    }

    /** Prvo pokušaj Androidovu aplikaciju postavki za TV, pa običnu, pa bilo koju. */
    private boolean openAndroidScreen(String action) {
        for (String pkg : new String[]{"com.android.tv.settings", "com.android.settings", null}) {
            Intent i = new Intent(action);
            if (pkg != null) i.setPackage(pkg);
            if (open(i)) return true;
        }
        if (Settings.ACTION_DEVICE_INFO_SETTINGS.equals(action) || Settings.ACTION_SETTINGS.equals(action)) {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.setClassName("com.android.tv.settings", "com.android.tv.settings.MainSettings");
            return open(i);
        }
        return false;
    }

    // ── Dozvola "Prikaz preko drugih aplikacija" (za samostalno pokretanje na Androidu 10+) ──
    private void maybeAskOverlay() {
        if (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(this)) return;
        SharedPreferences p = prefs(this);
        if (p.getBoolean(PREF_ASKED_OVERLAY, false)) return;
        p.edit().putBoolean(PREF_ASKED_OVERLAY, true).apply();
        handler.postDelayed(() -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Samostalno pokretanje vaktije")
                .setMessage("Da bi se vaktija sama pojavila kad se TV uključi, Android traži dozvolu "
                        + "\"Prikaz preko drugih aplikacija\".\n\nNa sljedećem ekranu uključite je za \"Vaktija\".")
                .setPositiveButton("Otvori postavku", (d, w) -> openOverlaySettings(false))
                .setNegativeButton("Kasnije", null)
                .show(), 4000);
    }

    private void openOverlaySettings(boolean fromMenu) {
        if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) {
            if (fromMenu) toast("Dozvola je već uključena.");
            return;
        }
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
        if (!open(i)) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Postavka nije dostupna na ovom TV-u")
                    .setMessage("Ovaj TV ne prikazuje tu postavku. Upute za uključivanje preko računara "
                            + "(adb) su u README fajlu android-tv aplikacije.\n\nVaktija i bez toga radi; "
                            + "samo je nakon uključivanja TV-a možda treba jednom otvoriti.")
                    .setPositiveButton("U redu", null)
                    .show();
        }
    }

    private boolean open(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    static String versionName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** Može li se vaktija sama vratiti na ekran (uključeno i nije pauzirano izlazom). */
    static boolean autoAllowed(Context c) {
        SharedPreferences p = prefs(c);
        return p.getBoolean(PREF_AUTOSTART, true) && System.currentTimeMillis() > p.getLong(PREF_PAUSED_UNTIL, 0);
    }

    /** Otvori vaktiju (iz pozadine: nakon uključivanja, buđenja, ažuriranja). */
    static void launch(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try { c.startActivity(i); } catch (Exception ignored) { }
    }

    private static long msUntil(int hour, int minute) {
        Calendar now = Calendar.getInstance(), t = (Calendar) now.clone();
        t.set(Calendar.HOUR_OF_DAY, hour);
        t.set(Calendar.MINUTE, minute);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (!t.after(now)) t.add(Calendar.DAY_OF_MONTH, 1);
        return t.getTimeInMillis() - now.getTimeInMillis();
    }

    private static final String OFFLINE_HTML =
            "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width'>"
            + "<style>html,body{height:100%;margin:0}body{display:flex;align-items:center;justify-content:center;"
            + "background:#17603F;color:#fff;font-family:sans-serif;text-align:center}"
            + "h1{font-size:6vh;margin:0 0 2vh}p{font-size:3.2vh;margin:0;opacity:.85}</style></head><body><div>"
            + "<h1>Vaktija – Džemat Bičer</h1><p>Nema internet veze. Vaktija će se sama pojaviti čim se veza uspostavi.</p>"
            + "</div></body></html>";
}
