package ba.dzematbicer.vaktija;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Zakazano buđenje TV-a ujutro (ili nakon testa). */
public class WakeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        NightPower.wakeUp(c, "alarm");
    }
}
