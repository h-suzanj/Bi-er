#!/usr/bin/env python3
"""
Pravi vaktija-kakanj.js iz tabele vaktija.ba (github.com/vaktija/vaktija.ba, src/data/vaktija.json).

Upotreba:  python3 scripts/napravi-vaktija-kakanj.py vaktija.json vaktija-kakanj.js

Tabela ima Sarajevo za svaki dan u godini (sekunde od ponoći, zimsko vrijeme) i razlike po gradovima
po mjesecima. Kakanj je lokacija 44. Skripta prvo provjeri da su podaci smisleni; ako nisu, prekida
s greškom i ne mijenja postojeći fajl (TV onda radi sa starom tabelom).
"""
import json
import sys

LOKACIJA = 44                       # Kakanj
OCEKIVANO_IME = "Kakanj"
DANA_U_MJESECU = [31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
# Razumni okviri (zimsko vrijeme, minute od ponoći) za zora, izlazak, podne, ikindija, akšam, jacija.
# Stvarni raspon za Kakanj ± 30 min (npr. zora 01:39–05:39 po zimskom računanju).
OKVIRI = [(69, 369), (206, 468), (662, 753), (800, 989), (944, 1211), (1031, 1326)]


def greska(poruka):
    sys.exit("GREŠKA: " + poruka + " — vaktija-kakanj.js NIJE promijenjen.")


def main(ulaz, izlaz):
    with open(ulaz, encoding="utf-8") as f:
        d = json.load(f)

    try:
        mjeseci = d["vaktija"]["months"]
        razlike = d["differences"][LOKACIJA]["months"]
        ime = d["locations"][LOKACIJA]
    except (KeyError, IndexError, TypeError) as e:
        greska("neočekivan format tabele (%s)" % e)

    if ime != OCEKIVANO_IME:
        greska("lokacija %d je '%s', a očekivan je '%s'" % (LOKACIJA, ime, OCEKIVANO_IME))
    if len(mjeseci) != 12 or len(razlike) != 12:
        greska("tabela nema 12 mjeseci")

    baza = []
    for m, mj in enumerate(mjeseci):
        dani = mj["days"]
        if len(dani) != DANA_U_MJESECU[m]:
            greska("mjesec %d ima %d dana umjesto %d" % (m + 1, len(dani), DANA_U_MJESECU[m]))
        red = []
        for n, dan in enumerate(dani):
            v = dan["vakat"]
            if len(v) != 6 or any(x % 60 for x in v):
                greska("neispravan dan %d.%d." % (n + 1, m + 1))
            minute = [x // 60 for x in v]
            if minute != sorted(minute):
                greska("vremena nisu poredana za %d.%d." % (n + 1, m + 1))
            red.append(minute)
        baza.append(red)

    raz = []
    for m, mj in enumerate(razlike):
        v = mj["vakat"]
        if len(v) != 6 or any(x % 60 or abs(x) > 1800 for x in v):
            greska("neispravna razlika za Kakanj, mjesec %d" % (m + 1))
        raz.append([x // 60 for x in v])

    # Konačna vremena za Kakanj moraju biti u razumnim okvirima
    for m in range(12):
        for n, red in enumerate(baza[m]):
            for i, x in enumerate(red):
                t = x + raz[m][i]
                lo, hi = OKVIRI[i]
                if not lo <= t <= hi:
                    greska("vrijeme izvan okvira za %d.%d. (namaz %d: %02d:%02d)" % (n + 1, m + 1, i, t // 60, t % 60))

    js = """// Vaktija za Kakanj bez interneta — iz podataka vaktija.ba (github.com/vaktija/vaktija.ba, src/data/vaktija.json),
// koji prate takvim Islamske zajednice: Sarajevo za svaki dan + razlika za Kakanj po mjesecima.
// Isti račun koristi i vaktija.ba: ljeti (CEST) se dodaje 1 sat.
// Ovaj fajl pravi scripts/napravi-vaktija-kakanj.py (GitHub akcija ga osvježava jednom mjesečno) — ne mijenjati ručno.
(function () {
    // B[mjesec][dan] = [zora, izlazak, podne, ikindija, akšam, jacija] za Sarajevo, u minutama od ponoći (zimsko vrijeme)
    var B = %s;
    // D[mjesec] = razlika za Kakanj u minutama
    var D = %s;
    function lastSunday(y, m) { var x = new Date(y, m + 1, 0); x.setDate(x.getDate() - x.getDay()); return x; }
    function isDST(dt) {
        var d = new Date(dt.getFullYear(), dt.getMonth(), dt.getDate());
        return d >= lastSunday(d.getFullYear(), 2) && d < lastSunday(d.getFullYear(), 9);
    }
    function p2(n) { return (n < 10 ? '0' : '') + n; }
    // Vraća ["HH:MM" × 6]: zora, izlazak sunca, podne, ikindija, akšam, jacija
    window.vaktijaKakanj = function (date) {
        var dt = date || new Date(), m = dt.getMonth(), day = dt.getDate() - 1;
        var row = B[m][Math.min(day, B[m].length - 1)], add = isDST(dt) ? 60 : 0;
        return row.map(function (v, i) { var t = (v + D[m][i] + add + 1440) %% 1440; return p2(Math.floor(t / 60)) + ':' + p2(t %% 60); });
    };
})();
""" % (json.dumps(baza, separators=(",", ":")), json.dumps(raz, separators=(",", ":")))

    with open(izlaz, "w", encoding="utf-8") as f:
        f.write(js)
    print("OK: %s napravljen (Kakanj, %d dana)." % (izlaz, sum(len(m) for m in baza)))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
