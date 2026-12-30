# Wachtl Scan (Android)

Ein Handwerkszeug für IT-Consultants: Netz scannen, Geräte und offene Dienste sehen, WLAN messen
und daraus begründete Empfehlungen für UniFi- und Huawei-Umgebungen ableiten.

Die App ist eigenständig – sie braucht **keinen** Wachtl-Server. Sie nutzt dieselben Ideen wie der
[Netzwerkscan](NETZWERKSCAN.md) und die [Switch-Topologie](TOPOLOGIE.md) des Servers, aber vom
Handy aus und für den Einsatz vor Ort.

Quelle: [`android/`](../android) · Empfehlungs-Handbuch: [ANDROID-WLAN-EMPFEHLUNGEN.md](ANDROID-WLAN-EMPFEHLUNGEN.md)

---

## Aufbau: vier Bereiche

Die App hat unten vier Tabs. Was zusammengehört, liegt im selben Tab als Unterbereich
(Segment-Leiste oben).

| Tab | Unterbereich | Was es tut |
| --- | --- | --- |
| **Start** | – | Kennzahlen, Scan starten, offene Punkte, Hinweis auf den autorisierten Test |
| **Netz** | Geräte | IP-Liste mit offenen Ports; Tippen auf 80/443/8080 … öffnet den Browser |
| | Topologie | Baum Gateway → Switches → Geräte (noch Beispieldaten, siehe Stand) |
| **WLAN** | Verbindung | Eigene Verbindung: Signal, Kanal, Rate, dBm-Legende |
| | Funknetze | Alle SSIDs mit ihren Access Points, Kanal, Breite, Verschlüsselung |
| | Optimierung | Empfehlungen aus den Messwerten, je mit UniFi- und Huawei-Einstellung |
| | Orten | Einen Access Point suchen: laufende Messung mit wärmer/kälter (siehe unten) |
| **Befunde** | Liste | Auffällige Dienste aus dem Scan, nach Dringlichkeit |
| | Zugänge | SNMP-Zugänge und PDF-Bericht (noch nicht umgesetzt) |

---

## Was die App wirklich misst

### Netz-Scan (Tab Netz → Geräte)

1. Eigenes IPv4-Netz bestimmen (`/24` rund um die eigene Adresse).
2. Für jede der 254 Adressen: TCP-Verbindungsversuch auf 80, 443, 445 und 22, zusätzlich ein Ping.
   Antwortet eines davon, gilt das Gerät als vorhanden.
3. Für gefundene Geräte: TCP-Connect auf die Portliste (21, 22, 23, 25, 53, 80, 139, 143, 443, 445,
   515, 554, 631, 993, 1883, 3306, 3389, 5000, 5001, 5432, 5900, 8006, 8080, 8443, 9100).
4. Name über Reverse-DNS, soweit vorhanden.
5. Ein Gerät mit SNMP oder mit SSH/Telnet **und** Weboberfläche gilt als Switch.

Es werden **nur normale TCP-Verbindungen** aufgebaut – kein SYN-Scan, keine Exploits, keine
Anmeldeversuche. Gescannt wird ausschließlich das Netz, in dem das Handy selbst hängt.

**Port antippen** öffnet den Browser mit dem passenden Protokoll und Port, z. B. `https://192.168.1.2:8443`.

### WLAN (Tab WLAN)

Die App liest die WLAN-Scan-Liste von Android und gruppiert die BSSIDs je SSID – so wird aus
„zwölf Funkzellen" die Aussage „drei WLANs, eines davon mit vier Access Points".

Je Access Point: Empfangsstärke (dBm), Kanal, Frequenz, Kanalbreite, Verschlüsselung und ob
802.11r (Fast Transition) angekündigt wird.

Daraus leitet der Advisor Empfehlungen ab. Jede nennt **die gemessenen Werte**, **was zu tun ist**
und **wo es in UniFi bzw. Huawei eingestellt wird**. Die Regeln und die Begründung dahinter stehen
vollständig im [Handbuch](ANDROID-WLAN-EMPFEHLUNGEN.md).

### Einen Access Point orten

In der Liste der Funknetze einen Access Point antippen, oder unter Verbindung den verbundenen AP.
Die App misst dann fortlaufend und zeigt den Wert groß an, dazu **wärmer oder kälter** als
Veränderung der letzten Messwerte, eine Verlaufskurve und den stärksten Punkt seit dem
Zurücksetzen.

Das Tempo hängt davon ab, welcher AP gesucht wird:

| Ziel | Takt | Warum |
| --- | --- | --- |
| verbundener AP | etwa 1 Messwert je Sekunde | die eigene Verbindung wird nicht gedrosselt |
| jeder andere AP | je Scan, oft deutlich langsamer | Android erlaubt 4 Scans in 2 Minuten |

Steht die Anzeige still, meldet die App das und weist darauf hin, dass sich die Drosselung nur in
den **Entwickleroptionen des Handys** abschalten lässt („WLAN-Scan-Drosselung"). Aus der App
heraus geht das nicht.

**Zur Methode:** Aus dBm lässt sich keine Entfernung rechnen – Wände, Metall und Decken
verfälschen den Wert um 20 dB und mehr. Es zählt nur die Veränderung beim Gehen. Für die Richtung
einmal um die eigene Achse drehen: der Körper schirmt ab, der stärkste Wert zeigt grob zum Access
Point. Diese Hinweise stehen auch im Suchmodus selbst.

---

## Berechtigungen

| Berechtigung | Wofür | Wann |
| --- | --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Scan, eigene Netzdaten | immer, ohne Nachfrage |
| `NEARBY_WIFI_DEVICES` | Liste der Funknetze | ab Android 13, wird erfragt |
| `ACCESS_FINE_LOCATION` | Liste der Funknetze | bis Android 12, wird erfragt |

Android gibt die Liste der Funknetze nur mit einer dieser Berechtigungen heraus. Die App leitet
daraus **keinen Aufenthaltsort** ab; sie liest nur, welche Access Points zu hören sind. Ab
Android 13 ist die Berechtigung mit `neverForLocation` gekennzeichnet.

---

## Grenzen auf Android

- **WLAN-Scans sind begrenzt** – im Vordergrund etwa vier in zwei Minuten. Die App liest deshalb
  zuerst die zuletzt bekannte Liste und stößt nur auf Tippen einen neuen Scan an.
- **Keine MAC-Adressen fremder Geräte.** Ab Android 10 ist die ARP-Tabelle ohne Root gesperrt.
  Damit entfällt die Herstellererkennung über die MAC. Die App erkennt Geräte deshalb über ihre
  offenen Dienste, nicht über den Hersteller.
- **Keine Sicht des APs auf den Client.** Clientzahl, Kanalauslastung in Prozent und die
  tatsächliche Sendeleistung stehen nur im Controller (UniFi Network, iMaster NCE-Campus).
- **Ein Messpunkt ist keine Ausleuchtung.** Für eine Aussage über die Abdeckung an mehreren
  Stellen messen.

---

## Einsatz nur mit Auftrag

Die App prüft fremde Netze. Setze sie nur dort ein, wo der Kunde dich damit beauftragt hat.
Der Start-Bildschirm weist darauf hin. Standardzugänge für Switches werden erst geprüft, wenn der
Zugangs-Bereich umgesetzt ist, und auch dann nur nach ausdrücklicher Freigabe.

---

## Stand

| Bereich | Stand |
| --- | --- |
| Netz-Scan, Ports, Browser öffnen | fertig |
| Befunde aus dem Scan (Telnet, FTP, SMB) | fertig |
| WLAN-Verbindung, Funknetze, AP-Erkennung | fertig |
| WLAN-Empfehlungen mit UniFi/Huawei-Bezug | fertig |
| Access Point orten (wärmer/kälter) | fertig |
| Raumaufzeichnung auf einem Grundriss | geplant, siehe unten |
| Topologie-Baum | Beispieldaten, braucht SNMP |
| SNMP-Zugänge, Standardzugänge prüfen | offen |
| Speedtest, Sprachtest (MOS) | offen |
| PDF-Bericht | offen |

---

## Geplant: Raumaufzeichnung

Ziel ist eine Karte je Ebene, die zeigt, **wo wie viele Access Points gleichzeitig laut zu hören
sind** – genau die Überlappung, die Roaming-Probleme verursacht –, dazu die Abdeckung je AP und
die Zellgrenzen. Damit lässt sich dem Kunden das Problem zeigen statt vorrechnen.

**Automatisch geht das auf Android nicht.** Es gibt keine brauchbare Innenraum-Ortung: GPS fällt
in Gebäuden aus, und eine Laufspur aus Schrittzähler und Kompass driftet, weil das Magnetfeld
neben Stahlträgern, Kabeltrassen und Serverschränken unbrauchbar ist – also genau dort, wo
gemessen wird. Der Luftdrucksensor kann immerhin einen **Stockwerkwechsel** erkennen (etwa ±1 m)
und Messpunkte der richtigen Ebene zuordnen.

Der Weg ist deshalb eine geführte Aufzeichnung: Der Consultant tippt an, wo er steht, die App
schreibt dort alle hörbaren BSSIDs mit dBm mit.

Woher der Grundriss kommt, wenn der Kunde keinen hat – nach Praxistauglichkeit:

1. **Fluchtwegplan abfotografieren.** In gewerblichen Gebäuden hängen Flucht- und Rettungspläne an
   den Ausgängen. Foto, vier Ecken zum Entzerren antippen, zwei Punkte mit bekanntem Abstand für
   den Maßstab. Löst das Problem in den meisten Objekten.
2. **Selbst skizzieren.** Räume als Polygone auf einem Raster, Längen per Laser-Entfernungsmesser
   oder abgeschritten (Schrittlänge einmal kalibrieren, dann ±5 bis 10 %). Funktioniert auf jedem
   Gerät.
3. **Kamera mit ARCore.** Raumecken antippen, die App zieht das Polygon, auf einige Zentimeter
   genau – aber **raumweise**: nur auf zertifizierten Geräten, braucht Licht und Struktur, und das
   Tracking reißt durch Türen und dunkle Flure ab. Als Bequemlichkeit auf Punkt 2, nicht als
   Fundament.
4. **GPS nur für außen.** Drinnen unbrauchbar, aber gut für den Gebäudeumriss aus OpenStreetMap
   und die Nordrichtung.

Für WLAN-Optimierung reicht eine Skizze mit den richtigen Räumen, den richtigen Türen und
Abständen auf etwa 10 % genau. Mehr Genauigkeit ändert an keiner Empfehlung etwas.

---

## Bauen

Voraussetzung: JDK 17 oder neuer und das Android SDK (Plattform 35, Build-Tools).

```bash
cd android
./gradlew assembleDebug
# Ergebnis: app/build/outputs/apk/debug/app-debug.apk
```

Die CI baut die APK bei jeder Änderung unter `android/` und hängt sie als Artefakt an den Lauf:
[`.github/workflows/android.yml`](../.github/workflows/android.yml).

### Aufbau im Code

| Pfad | Inhalt |
| --- | --- |
| `MainActivity.kt` | Navigation, Tabs und Unterbereiche |
| `ScanViewModel.kt` | Zustand von Netz-Scan und WLAN |
| `scan/LanScanner.kt` | Geräte- und Portsuche im eigenen Netz |
| `wifi/Ap.kt` | Access Point, Band, Kanal, dBm-Deutung |
| `wifi/WifiScanner.kt` | WLAN-Scan und Berechtigungen |
| `wifi/WifiAdvisor.kt` | die Empfehlungsregeln |
| `ui/` | Theme, Bausteine und Screens |

Das Logo kommt aus [`brand/render.py`](../brand/render.py): das Zeichen steckt als Vektor in
`res/drawable/ic_launcher_foreground.xml`, die Kachel in `ic_launcher_background` (`#0060E0`).
