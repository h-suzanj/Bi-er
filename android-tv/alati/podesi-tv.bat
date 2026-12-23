@echo off
chcp 65001 >nul
title Vaktija - podesavanje TV-a (jednom)
cd /d "%~dp0"
echo ============================================================
echo  Vaktija - jednokratno podesavanje TV-a
echo  TV se nikad ne gasi sam, bez cuvara ekrana, vaktija se
echo  sama pokrece nakon ukljucivanja.
echo ============================================================
echo.
if not exist adb.exe (
  echo Nema adb.exe u ovom folderu.
  echo Preuzmite "SDK Platform-Tools for Windows" sa:
  echo   https://developer.android.com/tools/releases/platform-tools
  echo raspakujte ga i stavite ovaj fajl u folder platform-tools, pored adb.exe.
  echo.
  pause
  exit /b 1
)
echo Na TV-u mora biti ukljuceno: Opcije za programere ^> Otklanjanje gresaka
echo (USB/mrezno ili "Bezicno otklanjanje gresaka"). Racunar i TV u istoj mrezi.
echo.
echo Ako TV koristi "Bezicno otklanjanje gresaka" (Android 11+), prvo se uparuje:
echo na TV-u izaberite "Upari uredjaj pomocu koda" i upisite adresu koju TV pokaze.
set PAIR=
set /p PAIR=Adresa za uparivanje IP:PORT (ili samo Enter ako ne treba): 
if not "%PAIR%"=="" adb pair %PAIR%
echo.
set ADDR=
set /p ADDR=Adresa TV-a za povezivanje (npr. 192.168.1.50 ili 192.168.1.50:37123): 
if "%ADDR%"=="" (echo Niste upisali adresu. & pause & exit /b 1)
echo %ADDR% | find ":" >nul || set ADDR=%ADDR%:5555
adb connect %ADDR%
echo.
echo Ako TV pita "Dozvoliti otklanjanje gresaka?" - izaberite Uvijek dozvoli i OK.
timeout /t 5 >nul
adb -s %ADDR% wait-for-device
echo.
if exist vaktija-tv.apk (
  echo --- Instaliram vaktija-tv.apk na TV ---
  adb -s %ADDR% install -r vaktija-tv.apk
)
echo --- Dozvole za aplikaciju Vaktija ---
adb -s %ADDR% shell pm grant ba.dzematbicer.vaktija android.permission.WRITE_SECURE_SETTINGS
adb -s %ADDR% shell appops set ba.dzematbicer.vaktija SYSTEM_ALERT_WINDOW allow
adb -s %ADDR% shell appops set ba.dzematbicer.vaktija REQUEST_INSTALL_PACKAGES allow
adb -s %ADDR% shell appops set ba.dzematbicer.vaktija TURN_SCREEN_ON allow
adb -s %ADDR% shell dpm set-active-admin ba.dzematbicer.vaktija/.Admin
echo --- Postavke napajanja TV-a ---
adb -s %ADDR% shell settings put secure attentive_timeout -1
adb -s %ADDR% shell settings put secure sleep_timeout -1
adb -s %ADDR% shell settings put secure screensaver_enabled 0
adb -s %ADDR% shell settings put global stay_on_while_plugged_in 7
echo --- Gasenje TV-a nakon 4 sata (ErP), ako TV dozvoljava ---
adb -s %ADDR% root
timeout /t 5 >nul
adb connect %ADDR%
adb -s %ADDR% wait-for-device
adb -s %ADDR% shell setprop persist.sys.enable.erp false
adb -s %ADDR% shell setprop persist.sys.autosleep.time 0
echo.
set POCETNI=
echo Za pocetni ekran: prvo na TV-u u vaktiji Nazad - "Vaktija kao pocetni ekran" (kvacica).
set /p POCETNI=Postaviti vaktiju kao pocetni ekran TV-a (tipka Home, pokretanje nakon paljenja)? (D/N): 
if /i "%POCETNI%"=="D" (
  adb -s %ADDR% shell cmd package set-home-activity ba.dzematbicer.vaktija/.HomeAlias
)
echo --- Pokrecem vaktiju ---
adb -s %ADDR% shell am force-stop ba.dzematbicer.vaktija
adb -s %ADDR% shell am start -n ba.dzematbicer.vaktija/.MainActivity
echo.
echo Gotovo. Na TV-u: Nazad ^> meni - "TV se nikad ne gasi" treba imati kvacicu.
echo Opcije za programere na TV-u sada mozete iskljuciti.
echo.
pause
