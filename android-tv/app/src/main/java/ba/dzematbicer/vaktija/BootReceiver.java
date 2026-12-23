package ba.dzematbicer.vaktija;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Nakon uključivanja TV-a (ili nove verzije aplikacije) otvori vaktiju. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (a == null) return;
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            // Novo uključivanje: poništi eventualni "Izađi na 2 sata"
            MainActivity.prefs(c).edit().remove(MainActivity.PREF_PAUSED_UNTIL).apply();
        }
        PowerSettings.apply(c);   // TV se nikad ne gasi sam (ako je dozvola data)
        if (!MainActivity.prefs(c).getBoolean(MainActivity.PREF_AUTOSTART, true)) return;
        BudanService.start(c);
        MainActivity.launch(c);
    }
}
