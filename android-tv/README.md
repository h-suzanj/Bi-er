# Vaktija – Android TV aplikacija

Aplikacija prikazuje TV vaktiju (`vaktija.html`) preko cijelog ekrana na Android TV-u ili Android TV boxu.

- **Ekran se ne gasi** i ne pali se čuvar ekrana dok je vaktija otvorena.
- **Sama se pokreće** kad se TV/box uključi i kad se probudi iz stanja mirovanja.
- **Radi potpuno bez interneta**, i od prvog pokretanja: stranica vaktije, takvim za cijelu godinu, pozadina i fontovi (Cairo, Amiri) ugrađeni su u aplikaciju.
  Kad ima interneta, uzima najnoviju verziju stranice s GitHuba i pamti je; bez interneta koristi zadnju zapamćenu, a ako nje nema – ugrađenu.
  Izmjene iz aplikacije Moj džemat stižu kad ima interneta; bez njega ostaju zadnje primljene.
- **TV se nikad ne gasi sam** – uz jednokratnu dozvolu s računara (vidi dolje) vaktija sama isključi
  automatsko gašenje TV-a (i evropsko „nakon 4 sata bez daljinskog“), uspavljivanje i čuvar ekrana, i provjerava to svaki sat.
- **Pazite na sat:** vaktija računa od sata uređaja. Jeftini boxovi bez interneta nakon nestanka struje mogu imati pogrešno vrijeme – tada ga podesite ručno u postavkama (Datum i vrijeme).
- Svaku noć u 03:30 se osvježi, da preuzme izmjene stranice.
- Izmjene sabaha, ramazana i obavijesti iz aplikacije **Moj džemat** pojavljuju se kao i do sada (u roku od ~10 minuta).
- Izgled vaktije je na stranici `vaktija.html` – **za izmjene vaktije ne treba nova aplikacija**, TV ih preuzme sam.

## Daljinski upravljač

| Tipka | Šta radi |
|---|---|
| **Nazad** ili **Meni** (ili dugo držanje **OK**) | otvara meni vaktije |
| ostale tipke | ništa – vaktija se ne može slučajno zatvoriti |

U meniju:
- **Osvježi vaktiju**
- **Vrati vaktiju na ekran nakon uključivanja TV-a** (uključeno / isključeno)
- **Vaktija kao početni ekran** – tipka Home uvijek vodi na vaktiju (radi na običnom Android TV-u; na Google TV-u često ne)
- **Dozvoli samostalno pokretanje** – otvara postavku „Prikaz preko drugih aplikacija“
- **TV se nikad ne gasi** – pokazuje koje postavke napajanja vaktija drži (✓ kad je dozvola data)
- **Postavke TV-a**
- **Izađi iz vaktije (na 2 sata)** – za korištenje TV-a za nešto drugo; nakon 2 sata ili ponovnog uključivanja vaktija se opet sama vraća

---

## 1. Jednokratno: potpisni ključ u GitHub tajne

Android dozvoljava instalaciju nove verzije preko stare samo ako je potpisana **istim ključem**.
Ključ je u folderu `NE-UPLOADATI-potpis` (dobijen u zipu). **Taj folder se ne uploada u repo.**

Na GitHubu: repo **Bi-er → Settings → Secrets and variables → Actions → New repository secret**:

| Name | Secret |
|---|---|
| `TV_KEYSTORE` | cijeli sadržaj fajla `potpis-base64.txt` |
| `TV_KEYSTORE_PASS` | sadržaj fajla `potpis-lozinka.txt` |

Folder `NE-UPLOADATI-potpis` sačuvajte negdje sigurno (npr. USB ili privatni Drive) – ako se izgubi, nova verzija će se moći instalirati samo nakon brisanja stare.

## 2. Upload u repo

U repo uploadati (Add file → Upload files, prevući foldere):
- folder `android-tv/` (cijeli)
- fajl `.github/workflows/android-tv.yml`

GitHub zatim sam napravi aplikaciju (kartica **Actions → Android TV aplikacija**, traje 3–5 minuta)
i spremi je u repo kao `vaktija-tv.apk`. Nakon još minut-dva dostupna je na:

**https://h-suzanj.github.io/Bi-er/vaktija-tv.apk**

## 3. Instalacija na TV / box

**Najlakše – aplikacija Downloader:**
1. Na TV-u u Google Play instalirajte aplikaciju **Downloader** (by AFTVnews).
2. Otvorite je i upišite adresu: `h-suzanj.github.io/Bi-er/vaktija-tv.apk`
3. Kad TV pita, dozvolite instalaciju iz nepoznatih izvora **za Downloader**
   (Postavke → Aplikacije → Sigurnost i ograničenja → Nepoznati izvori → Downloader).
4. Instalirajte i otvorite **Vaktija**.

**Ili preko USB-a:** preuzmite `vaktija-tv.apk` na računaru, kopirajte na USB, na TV-u otvorite
upravitelj fajlova (npr. „File Commander“ ili „X-plore“) i pokrenite fajl.

## 4. Prvo pokretanje

1. Vaktija pita za dozvolu **„Prikaz preko drugih aplikacija“** – uključite je za **Vaktija**.
   To Androidu 10 i novijem treba da bi se vaktija sama pojavila nakon uključivanja TV-a.
2. U postavkama TV-a/boxa, ako postoji:
   - **Čuvar ekrana / Ambient mode**: isključite (vaktija ga ionako blokira dok je otvorena).
   - **Automatsko isključivanje / Energy saver**: „Nikad“.
   - Na samom TV-u (ne boxu) isključite eko-funkciju „Isključi ako nema signala/aktivnosti“.

## 5. Jednom s računara: TV se nikad ne gasi (preporučeno)

Novi TV-ovi u Evropi se **sami gase nakon 4 sata bez pritiska na daljinski**, čak i dok je vaktija otvorena.
Android dozvoljava da to aplikacija isključi samo uz posebnu dozvolu koja se daje **jednom s računara**.
Isto podešavanje uključi i samostalno pokretanje na TV-ima koji nemaju postavku „Prikaz preko drugih aplikacija“.

1. **Na TV-u uključite Opcije za programere:** Postavke → Sistem (ili Postavke uređaja) → O uređaju →
   7 puta kliknite na **Verzija OS-a / Build**. Zatim u Opcijama za programere uključite
   **Otklanjanje grešaka putem mreže** ili **Bežično otklanjanje grešaka**.
   Pogledajte IP adresu TV-a (Postavke → Mreža).
2. **Na računaru (Windows):** preuzmite *SDK Platform-Tools for Windows* sa
   https://developer.android.com/tools/releases/platform-tools , raspakujte i u folder `platform-tools`
   (pored `adb.exe`) kopirajte `alati/podesi-tv.bat`.
3. Pokrenite `podesi-tv.bat` (dvoklik), upišite adresu TV-a, a na TV-u potvrdite **Uvijek dozvoli**.

   **Na Mac-u:** preuzmite *SDK Platform-Tools for Mac*, raspakujte i u folder `platform-tools` kopirajte
   `alati/podesi-tv.command`. Desni klik na `podesi-tv.command` → **Open** → **Open**
   (prvi put macOS pita jer je fajl s interneta). Ili u Terminalu: `bash podesi-tv.command`.
4. Na TV-u: **Nazad → meni** – stavka **„TV se nikad ne gasi“** treba imati ✓.

Dozvola ostaje i nakon gašenja, ažuriranja vaktije i isključivanja Opcija za programere.
Ako TV ima i svoju posebnu eko-postavku (npr. TCL: Napajanje → „Automatsko isključivanje“ / „Tajmer mirovanja“), provjerite i nju.

Bez ovog koraka vaktija radi normalno, samo u postavkama TV-a ručno stavite: Ušteda energije → **Nikad**,
Čuvar ekrana → **Isključen**, Automatsko isključivanje → **Isključeno**.

## 6. Nova verzija aplikacije – sama se instalira

Svaka izmjena u folderu `android-tv/` na GitHubu automatski napravi novu verziju (`vaktija-tv.apk` + `vaktija-tv.json`).
**TV je preuzme i instalira sam**: provjerava 2 minute nakon pokretanja i zatim svakih 6 sati
(ili odmah: Nazad → meni → „Provjeri ima li nova verzija aplikacije“). Vaktija se nakon toga sama ponovo otvori.

- Android 12 i noviji: instalira se bez ikakvog pitanja.
- Stariji Android: TV jednom pita „Instalirati?“ – potvrdite daljinskim.
- Prvi put TV može tražiti dozvolu „Instaliraj nepoznate aplikacije“ za **Vaktija** – uključite je
  (ili je uključi `podesi-tv.bat`).
- Instalira se samo verzija potpisana istim ključem – tuđi APK se ne može podmetnuti.

Napomena: samoažuriranje čita `h-suzanj.github.io/Bi-er/vaktija-tv.json`, dakle radi kad je aplikacija u repou **Bi-er**
(test-repo bez GitHub Pages ga ne objavljuje – tu se nova verzija instalira ručno).
Izmjene same vaktije (`vaktija.html`, hadisi, izgled) ionako ne trebaju novu aplikaciju.

## Tehnički

- Java, bez dodatnih biblioteka; Android 7.0+ (minSdk 24), targetSdk 34.
- `MainActivity` – WebView preko cijelog ekrana, `FLAG_KEEP_SCREEN_ON`, oporavak ako se WebView sruši.
- `OfflineWeb` – fajlovi stranice: internet → zadnja zapamćena kopija → kopija u `app/src/main/assets/web/`; fontovi uvijek iz aplikacije.
  Workflow pri svakoj izgradnji osvježi `assets/web/` iz repoa (ili s h-suzanj.github.io).
- `BootReceiver` – pokretanje nakon uključivanja i nakon ažuriranja aplikacije.
- `BudanService` – vraća vaktiju kad se ekran upali / ugasi čuvar ekrana.
- `Updater` – samoažuriranje preko `PackageInstaller` (Android 12+: `USER_ACTION_NOT_REQUIRED`).
- `PowerSettings` – uz `WRITE_SECURE_SETTINGS` (adb) drži `attentive_timeout`, `sleep_timeout` = -1, čuvar ekrana isključen, `stay_on_while_plugged_in` = 7.
- Izgradnja: `.github/workflows/android-tv.yml` (Gradle 8.11, Android Gradle Plugin 8.7, Java 17).
- Ručna izgradnja na računaru s Android Studiom: otvoriti folder `android-tv`, Build → Build APK.
