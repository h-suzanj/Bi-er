package ba.dzematbicer.vaktija;

import android.app.admin.DeviceAdminReceiver;

/** Dozvola "Administrator uređaja" samo za gašenje ekrana noću (lockNow). Daje se s računara: dpm set-active-admin. */
public class Admin extends DeviceAdminReceiver { }
