#!/bin/bash
# Vaktija – jednokratno podešavanje TV-a (Mac).
# TV se nikad ne gasi sam, bez čuvara ekrana, vaktija se sama pokreće i ažurira.
# Pokretanje: stavite ovaj fajl u folder platform-tools (pored adb) i dvoklik,
# ili u Terminalu:  bash podesi-tv.command

cd "$(dirname "$0")" || exit 1
PKG=ba.dzematbicer.vaktija

echo "============================================================"
echo " Vaktija - jednokratno podešavanje TV-a"
echo "============================================================"
echo

if [ -x ./adb ]; then ADB=./adb
elif command -v adb >/dev/null 2>&1; then ADB=adb
else
  echo "Nema programa adb."
  echo "Preuzmite 'SDK Platform-Tools for Mac' sa:"
  echo "  https://developer.android.com/tools/releases/platform-tools"
  echo "raspakujte ga i stavite ovaj fajl u folder platform-tools (pored adb)."
  echo
  read -r -p "Pritisnite Enter za izlaz..." _
  exit 1
fi
xattr -d com.apple.quarantine "$ADB" 2>/dev/null   # da macOS ne blokira adb

echo "Na TV-u mora biti uključeno: Opcije za programere > Otklanjanje grešaka"
echo "(USB/mrežno ili 'Bežično otklanjanje grešaka'). Mac i TV u istoj mreži."
echo
echo "Ako TV koristi 'Bežično otklanjanje grešaka' (Android 11+), prvo se uparuje:"
echo "na TV-u izaberite 'Upari uređaj pomoću koda' i upišite adresu koju TV pokaže."
read -r -p "Adresa za uparivanje IP:PORT (ili samo Enter ako ne treba): " PAIR
if [ -n "$PAIR" ]; then "$ADB" pair "$PAIR"; fi
echo
read -r -p "Adresa TV-a za povezivanje (npr. 192.168.1.50 ili 192.168.1.50:37123): " ADDR
if [ -z "$ADDR" ]; then echo "Niste upisali adresu."; read -r -p "Enter za izlaz..." _; exit 1; fi
case "$ADDR" in *:*) ;; *) ADDR="$ADDR:5555" ;; esac

"$ADB" connect "$ADDR"
echo
echo "Ako TV pita 'Dozvoliti otklanjanje grešaka?' - izaberite Uvijek dozvoli i OK."
sleep 5
"$ADB" -s "$ADDR" wait-for-device

run() { "$ADB" -s "$ADDR" shell "$@"; }
echo
if [ -f vaktija-tv.apk ]; then
  echo "--- Instaliram vaktija-tv.apk na TV ---"
  "$ADB" -s "$ADDR" install -r vaktija-tv.apk
fi
echo "--- Dozvole za aplikaciju Vaktija ---"
run pm grant $PKG android.permission.WRITE_SECURE_SETTINGS
run appops set $PKG SYSTEM_ALERT_WINDOW allow
run appops set $PKG REQUEST_INSTALL_PACKAGES allow
run appops set $PKG TURN_SCREEN_ON allow
run dpm set-active-admin $PKG/.Admin
echo "--- Postavke napajanja TV-a ---"
run settings put secure attentive_timeout -1
run settings put secure sleep_timeout -1
run settings put secure screensaver_enabled 0
run settings put global stay_on_while_plugged_in 7
echo "--- Gašenje TV-a nakon 4 sata (ErP), ako TV dozvoljava ---"
"$ADB" -s "$ADDR" root
sleep 5
"$ADB" connect "$ADDR"
"$ADB" -s "$ADDR" wait-for-device
run setprop persist.sys.enable.erp false
run setprop persist.sys.autosleep.time 0
echo
echo "Za početni ekran: prvo na TV-u u vaktiji Nazad - 'Vaktija kao početni ekran' (kvačica)."
read -r -p "Postaviti vaktiju kao početni ekran TV-a (tipka Home, pokretanje nakon paljenja)? (D/N): " HOMEQ
case "$HOMEQ" in [dD]*)
  run cmd package set-home-activity $PKG/.HomeAlias ;;
esac
echo "--- Pokrećem vaktiju ---"
run am force-stop $PKG
run am start -n $PKG/.MainActivity
echo
echo "Gotovo. Na TV-u: Nazad > meni - 'TV se nikad ne gasi' treba imati kvačicu."
echo "Opcije za programere na TV-u sada možete isključiti."
echo
read -r -p "Pritisnite Enter za izlaz..." _
