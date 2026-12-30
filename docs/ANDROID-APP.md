# Wachtl Scan (Android)

Ein Handwerkszeug für IT-Consultants: Netz scannen, Geräte und offene Dienste sehen, WLAN messen
und daraus begründete Empfehlungen für UniFi- und Huawei-Umgebungen ableiten.

Die App ist eigenständig – sie braucht **keinen** Wachtl-Server. Sie nutzt dieselben Ideen wie der
[Netzwerkscan](NETZWERKSCAN.md) und die [Switch-Topologie](TOPOLOGIE.md) des Servers, aber vom
Handy aus und für den Einsatz vor Ort.

Quelle: [`android/`](../android) · Empfehlungs-Handbuch: [ANDROID-WLAN-EMPFEHLUNGEN.md](ANDROID-WLAN-EMPFEHLUNGEN.md)

---

## Aufbau: fünf Bereiche

Die App hat unten vier Tabs. Was zusammengehört, liegt im selben Tab als Unterbereich
(Segment-Leiste oben).

| Tab | Unterbereich | Was es tut |
| --- | --- | --- |
| **Start** | – | Kennzahlen, Scan starten, offene Punkte, Hinweis auf den autorisierten Test |
| **Netz** | Geräte | IP-Liste mit offenen Ports; Tippen auf 80/443/8080 … öffnet den Browser |
| | Topologie | Ports mit VLAN, Geschwindigkeit und angeschlossenem Gerät, über SNMP gelesen |
| **WLAN** | Verbindung | Eigene Verbindung: Signal, Kanal, Rate, dBm-Legende |
| | Funknetze | SSIDs, je **physischem** Access Point gruppiert (beide Bänder = ein Gerät) |
| | Kanäle | Spektrum je Band (2,4 / 5 / 6 GHz), jeder AP als Glocke über seinem Kanal |
| | Optimierung | Empfehlungen aus den Messwerten, **je Band** gezählt, mit UniFi- und Huawei-Einstellung |
| | Tempo | Antwortzeit, Schwankung, Verlust, Durchsatz und geschätzte Sprachqualität |
| | Orten | Einen Access Point suchen: Nullmessung, Richtungspfeil, wärmer/kälter (siehe unten) |
| **Plan** | – | Grundriss aufnehmen und Messpunkte darauf setzen (siehe unten) |
| **Befunde** | Liste | Auffällige Dienste aus dem Scan, nach Dringlichkeit |
| | Zugänge | SNMP-Communities pflegen, Standard-Communities durchprobieren, prüfen wer antwortet |
| | Bericht | Alles Gemessene als PDF, auf dem Gerät erzeugt |

---

## Was die App wirklich misst

### Netz-Scan (Tab Netz → Geräte)

1. Eigenes IPv4-Netz bestimmen (`/24` rund um die eigene Adresse).
2. Für jede der 254 Adressen: TCP-Verbindungsversuch auf 80, 443, 445 und 22, zusätzlich ein Ping.
   Antwortet eines davon, gilt das Gerät als vorhanden.
3. Für gefundene Geräte: TCP-Connect auf die Portliste (21, 22, 23, 25, 53, 80, 139, 143, 443, 445,
   515, 554, 631, 993, 1883, 3306, 3389, 5000, 5001, 5432, 5900, 8006, 8080, 8443, 9100).
4. Name über Reverse-DNS, soweit vorhanden.
5. SNMP-Abfrage (nur bei Geräten, die nach Infrastruktur aussehen): `sysDescr`, `sysObjectID`
   und `sysName` über SNMPv2c, mit den Communities aus Befunde › Zugänge.
6. Einstufung in Geräteart, in dieser Reihenfolge:

| Reihenfolge | Grundlage | Beispiel |
| --- | --- | --- |
| 1 | Standardroute des Handys | das Gateway steht in der Routing-Tabelle, es wird nicht geraten |
| 2 | Druckerports 515, 631, 9100 | ein Brother mit Telnet und Weboberfläche ist ein Drucker, kein Switch |
| 3 | SNMP-`sysDescr` und Hersteller aus `sysObjectID` | „UniFi Switch", „Huawei S5720" |
| 4 | Hostname-Muster | `TL-SG105PE`, `DGS-…`, `USW-…`, `unifi…`, `DiskStation` |
| 5 | Offene Ports | 5000/5001 plus 445 deutet auf ein NAS |

Die App zeigt an jedem Gerät, **woher** die Einstufung stammt. Das ist wichtig: Eine Einstufung
aus einem Hostnamen ist eine Vermutung, eine aus SNMP ist eine Auskunft des Geräts.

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

**Vor dem Suchen die Nullmessung.** Allein die Handhaltung verschiebt die Empfangsstärke um
mehrere dB – oft mehr als ein paar Schritte. Die App misst deshalb zuerst zehn Werte im Stehen
und nimmt die Streuung daraus als Schwelle: Erst eine Änderung darüber gilt als „wärmer" oder
„kälter". Ohne Nullmessung rechnet sie vorsichtig mit ±6 dB.

**Der Richtungspfeil.** „Richtung suchen" antippen und sich langsam einmal im Kreis drehen. Die
App schreibt je 15-Grad-Sektor den besten Wert mit, der Lagesensor liefert die Blickrichtung.
Weil der eigene Körper den Access Point abschirmt, zeigt die stärkste Richtung zu ihm. Danach
steht ein Pfeil auf der Kompassscheibe, der beim Drehen des Handys im Raum stehen bleibt.

Der Pfeil wird nur dann als **deutlich** ausgewiesen, wenn der Unterschied zwischen bester und
schlechtester Richtung die eigene Streuung um mindestens 2 dB übersteigt. Sonst meldet die App
offen, dass keine Richtung erkennbar ist – das passiert bei sehr nahem AP, bei einem AP über der
Decke und bei starken Reflexionen.

Das Tempo hängt davon ab, welcher AP gesucht wird:

| Ziel | Takt | Warum |
| --- | --- | --- |
| verbundener AP | etwa 1 Messwert je Sekunde | die eigene Verbindung wird nicht gedrosselt |
| jeder andere AP | je Scan, oft deutlich langsamer | Android erlaubt 4 Scans in 2 Minuten |

Steht die Anzeige still, meldet die App das und weist darauf hin, dass sich die Drosselung nur in
den **Entwickleroptionen des Handys** abschalten lässt („WLAN-Scan-Drosselung"). Aus der App
heraus geht das nicht.

**Zur Methode:** Aus dBm lässt sich keine Entfernung rechnen – Wände, Metall und Decken
verfälschen den Wert um 20 dB und mehr. Es zählt nur die Veränderung beim Gehen und die Richtung
aus der Körperabschirmung. Der Lagesensor nutzt Kreisel, Beschleunigung und Magnetfeld; neben
Stahlträgern und Serverschränken ist die Nordrichtung unzuverlässig, für eine Drehung auf der
Stelle zählen aber nur die Winkel zueinander. Diese Hinweise stehen auch im Suchmodus selbst.

---

## Netzbaum: Ports und VLANs (Tab Netz → Topologie)

Vor dem Lesen steht dort, was schon aus dem Scan bekannt ist: Gateway aus der Standardroute,
Infrastruktur, übrige Geräte. **„Topologie lesen"** holt dann die Einzelheiten über SNMP.

### Was gelesen wird

| Tabelle | OID | Wofür |
| --- | --- | --- |
| `ifName`, `ifDescr`, `ifAlias` | `1.3.6.1.2.1.31.1.1.1.1`, `…2.2.1.2`, `…31.1.1.1.18` | Portname und die Beschriftung des Administrators |
| `ifOperStatus`, `ifHighSpeed`, `ifType` | `…2.2.1.8`, `…31.1.1.1.15`, `…2.2.1.3` | belegt, Geschwindigkeit, virtuelle Schnittstellen aussortieren |
| `dot1dBasePortIfIndex` | `1.3.6.1.2.1.17.1.4.1.2` | Bridge-Port → Schnittstelle |
| `dot1qTpFdbPort`, sonst `dot1dTpFdbPort` | `…17.7.1.2.2.1.2`, `…17.4.3.1.2` | welche MAC-Adressen an welchem Port gelernt wurden |
| `dot1qPvid` | `1.3.6.1.2.1.17.7.1.4.5.1.1` | ungetaggtes VLAN je Port |
| `dot1qVlanStaticName`, Egress- und Untagged-Masken | `…17.7.1.4.3.1.1/.2/.4` | VLAN-Namen, getaggte VLANs je Port |
| `lldpRemSysName`, `lldpRemPortId`, `lldpRemSysDesc` | `1.0.8802.1.1.2.1.4.1.1.9/.7/.10` | welcher Nachbar an welchem Port steckt |
| `ipNetToMediaPhysAddress` | `1.3.6.1.2.1.4.22.1.2` | ARP-Tabelle des Gateways: aus einer MAC wird eine IP |

Gelesen wird mit **GETBULK** (SNMPv2c, 25 Zeilen je Anfrage); antwortet ein Gerät darauf nicht,
fällt die Abfrage auf GETNEXT zurück. Je Zweig gelten Grenzen von 2000 Zeilen und 8 Sekunden,
damit eine große Adresstabelle die App nicht aufhält. Es wird **nur gelesen**, nie geschrieben.

### Wie daraus ein Port mit Inhalt wird

1. Die Adresstabelle zählt **Bridge-Ports**, nicht Schnittstellen – `dot1dBasePortIfIndex`
   übersetzt das.
2. Die gelernten MAC-Adressen gehen durch die **ARP-Tabelle des Gateways** und werden so zu IPs,
   und über den Scan zu Gerätenamen.
3. **LLDP** sticht die Adresstabelle: Meldet sich am Port ein Nachbar selbst, steht dessen Name
   da statt einer geratenen Zuordnung.
4. Ein Port mit mehr als vier gelernten Adressen oder mit einem Switch als Nachbarn gilt als
   **Uplink** und wird so gekennzeichnet.

LLDP zählt die eigenen Ports in einer eigenen Nummernreihe. Bei vielen Geräten ist sie gleich
dem `ifIndex`, bei anderen nicht – deshalb wird zuerst über den Portnamen zugeordnet, den LLDP
selbst meldet, und erst danach über die Nummer.

### Was fehlt, wird benannt

Gibt ein Gerät eine Tabelle nicht heraus, steht das unter dem Gerät als Lücke: keine
Bridge-Port-Tabelle, keine VLAN-Tabelle, keine Adresstabelle, keine LLDP-Nachbarn. Das ist
Absicht – eine fehlende Auskunft ist eine Information, eine erfundene Zuordnung ist ein Schaden.

Antwortet kein Gerät auf SNMP, verweist der Baum auf Befunde › Zugänge. Dort lässt sich eine
eigene Community eintragen; sie bleibt nur im Arbeitsspeicher und wird nicht abgelegt. Bei UniFi
wird SNMP im Netzwerk-Controller unter Einstellungen › System gesetzt, bei Huawei mit
`snmp-agent community read <name>`.

### Geprüft

`android/app/src/test/java/de/wachtl/scan/scan/SnmpTest.kt` prüft die SNMP-Schicht gegen einen
echten Agenten auf `127.0.0.1` (net-snmp genügt): GETBULK-Kodierung, Abbruch am Ende eines
Zweiges, Tabellenindizes, OID-Teile über 127 (die LLDP-OID beginnt mit `1.0.8802`) und
vorzeichenlose Zahlen. Läuft kein Agent, werden diese Tests übersprungen statt rot.

`speed/SpeedTestTest.kt` misst gegen einen eigenen HTTP-Server im Test und prüft, dass die
Durchsatzrechnung zu den gezählten Bytes passt, dass ein nicht erreichbares Ziel einen Fehler
meldet statt abzustürzen, und dass Verluste gezählt werden. `speed/MosTest.kt` prüft die
Schätzung der Sprachqualität: Laufzeit, Schwankung und Verlust müssen den Wert drücken, und er
muss im Bereich 1 bis 4,5 bleiben.

Alle Tests laufen mit `./gradlew testDebugUnitTest` und in der CI.

---

## Geschwindigkeit messen (Tab WLAN → Tempo)

Drei Ziele, weil die Antwort auf „das Netz ist langsam" davon abhängt, wo gemessen wird:

| Ziel | Gemessen wird | Wofür |
| --- | --- | --- |
| **Gateway** | Antwortzeit, Schwankung, Verlust | Hängt es am Funk oder am Hausnetz? |
| **Internet** | dazu Namensauflösung, Download und Upload | Wie schnell ist die Leitung nach draußen? |
| **Eigene Datei** | Antwortzeit und Download | Hausnetz messen, ohne dass Daten nach draußen gehen |

**Eigene Datei** ist der Weg für den Kundentermin: eine große Datei auf dem NAS oder auf dem
Wachtl-Server als Adresse eintragen, dann läuft die Messung im Haus. Der Internet-Test lädt
Zufallsdaten von `speed.cloudflare.com`; aus dem Kundennetz verlässt dabei nichts das Gerät
außer der Verbindung selbst.

### Was die Zahlen bedeuten – und was nicht

* **Antwortzeit ist kein Ping.** Android lässt eine App keine ICMP-Pakete senden. Gemessen wird
  die Dauer eines TCP-Verbindungsaufbaus. Das ist etwas mehr als ein Ping, weil die Gegenseite
  die Verbindung annehmen muss; als Vergleichswert über die Zeit und zwischen Strecken taugt es.
* **Die erste Sekunde zählt nicht.** Fenstergröße und Funkrate pendeln sich erst ein; wer sie
  mitmisst, misst zu langsam.
* **Sprachqualität ist eine Schätzung**, nach dem vereinfachten E-Modell (ITU-T G.107) aus
  Laufzeit, Schwankung und Verlust. Kein gemessener Anruf, aber die übliche Grundlage dafür, ob
  eine Telefonanlage über diese Strecke läuft. Ab 4,0 gut, unter 3,1 nicht brauchbar.
* **Der Durchsatz ist der des Handys an diesem Punkt**, nicht der des Anschlusses. Ein Handy mit
  2×2-Funk auf 80 MHz kommt nicht über rund 600 MBit/s brutto, egal was am Hausanschluss hängt.

---

## PDF-Bericht (Tab Befunde → Bericht)

Der Bericht entsteht **auf dem Gerät**, ohne Fremdpaket und ohne dass Daten das Handy verlassen.
Gespeichert wird über die Dateiauswahl des Systems, deshalb braucht die App keine
Speicherberechtigung.

Vor dem Erzeugen zeigt der Bildschirm, was im Bericht landen wird und was fehlt – so sieht man
noch beim Kunden, was nachzumessen ist, statt es hinterher zu vermissen.

**Inhalt:** Deckblatt mit Kunde, Standort und Bemerkung · Auf einen Blick · Befunde nach
Dringlichkeit · Geräteliste mit offenen Diensten und Herkunft der Einstufung · Ports und VLANs je
Switch samt Lücken · WLAN mit Funknetzen und Empfehlungen (je mit UniFi- und Huawei-Einstellung)
· Geschwindigkeitsmessungen · ein Abschnitt zum Zustandekommen, der auch sagt, was das Handy
nicht kann.

Gesetzt wird mit `PdfDocument` und `StaticLayout` aus Android selbst; der Satzspiegel steht in
`report/Page.kt`. A4, Seitenzahlen, Umbruch vor zu langen Abschnitten.

---

## Access Points zählen: je Band, je Gerät

Ein Access Point sendet je Band eine eigene BSSID; die 2,4- und die 5-GHz-BSSID eines Geräts
sind **ein** AP, nicht zwei. Die App erkennt das an der Struktur der Adresse: Hersteller leiten
die BSSIDs eines Geräts aus einer Grundadresse ab und ändern nur das erste und das letzte Byte.
Die vier mittleren Byte teilen sich die Funkmodule eines Geräts – genau danach gruppiert auch
UniFi. Das ist eine Schätzung aus dem, was in der Luft liegt, nicht die Wahrheit aus dem
Controller; in seltenen Fällen kann sie zwei Geräte zusammenfassen oder eines trennen.

Überlappung und Umbuchen sind **je Band** zu beurteilen: 2,4 und 5 GHz stören sich nicht
gegenseitig. Darum zählt die App erst auf ein Band eingeschränkt die physischen APs, nicht die
BSSIDs quer über die Bänder. Zwei APs, die je auf 2,4 und 5 GHz senden, sind damit „2 Access
Points", nicht „4".

## Spektrum (Tab WLAN → Kanäle)

Je Band ein Diagramm wie bei einem Spektrum-Analysator: x-Achse die Kanäle, y-Achse die
Empfangsstärke. Jeder AP steht als Glocke über seinem Kanal, die Breite ist die Kanalbreite,
die Höhe die Empfangsstärke; das verbundene Funkmodul ist hervorgehoben. So sieht man, wo sich
Kanäle überlappen und wo Platz ist. Die x-Achse folgt der Frequenz, deshalb stimmen die
Abstände auch auf 5 GHz, wo die Kanalnummern nicht gleichmäßig liegen.

## WLAN-Scans und Androids Drosselung

Android lässt eine App im Vordergrund nur etwa **vier Scans in zwei Minuten** zu. Die App rechnet
diese Grenze selbst mit (`wifi/ScanBudget.kt`): Statt den fünften Scan von Android ablehnen zu
lassen und als Fehler zu zeigen, steht ein Hinweis mit Countdown, wann der nächste geht – und die
zuletzt gelesene Liste bleibt stehen. Dauerhaft schneller geht es nur mit abgeschalteter
WLAN-Scan-Drosselung in den Entwickleroptionen des Prüf-Handys.

## Gerätedetails (Tab Netz → Geräte → Gerät antippen)

Jede Zeile der Geräteliste öffnet eine Detailansicht mit allem, was die App über die Adresse
weiß: Steckbrief (Adresse, **MAC**, Name, Hersteller, Einstufung mit Herkunft), angeschlossen an
welchen Switch-Port und in welchem VLAN, offene Dienste (Weboberflächen antippbar), die
SNMP-Antwort, und – bei Switches – die gelesenen Ports mit VLAN und Nachbar.

### Warum die MAC-Adresse nicht immer dasteht

Android gibt die MAC-Adressen anderer Geräte seit Version 10 nicht mehr heraus. Die App liest sie
stattdessen aus der **ARP-Tabelle des Gateways** per SNMP – also erst nach einem Topologie-Lauf
und nur, wenn das Gateway auf SNMP antwortet. Fehlt die MAC, sagt die Detailansicht das und
nennt den Weg: dem Gateway eine Lese-Community geben. Welches Gerät an welchem Switch-Port hängt,
kommt aus der Adresstabelle der Switches (Bridge-MIB): Die am Port gelernte MAC wird über die
ARP-Tabelle zur IP und damit zum Gerät.

## Zugangsdaten für Switches

Für die Ports eines Switches braucht die App Lesezugriff über SNMP. Drei Wege, vom groben zum
gezielten:

1. **Allgemeine Communities** (Befunde › Zugänge): Werden bei jedem Gerät versucht, das nach
   Infrastruktur aussieht. Gut für ein Netz mit einer einheitlichen Lese-Community.
2. **Standard-Communities durchprobieren** (Schalter in Zugänge): Probiert zusätzlich gängige
   Werkseinstellungen (`cisco`, `admin`, `manager`, `read` …). Langsamer – und antwortet ein
   Gerät darauf, ist das selbst ein Befund, weil jeder im Netz es auslesen kann.
3. **Zugang je Gerät** (in der Detailansicht): Eine Lese-Community nur für dieses eine Gerät,
   sofort geprüft. Für den TP-Link-Switch mit eigener Community oder einen HP-Switch, der auf die
   allgemeine Liste nicht antwortet.

Alle Angaben bleiben nur im Speicher der Sitzung und werden nicht auf dem Gerät abgelegt.

### Welcher Weg für welches Gerät

| Gerät | Ports/VLANs lesen über | Zugang |
| --- | --- | --- |
| HP/Aruba, Huawei, Cisco, TP-Link Smart/Managed (T1500G, TL-SG2xxx …) | SNMPv2c oder **SNMPv3** (Bridge-MIB, Q-BRIDGE, LLDP) | Community oder v3-Benutzer |
| UniFi (Gateway, Switches, APs) | **UniFi-Controller** | lokales Konto, Rolle „Nur ansehen" |
| TP-Link Easy Smart (TL-SG105E/PE, TL-SG108E/PE, TL-SG116E …) | **Weboberfläche** | Benutzer/Passwort, Werkseinstellung admin/admin |
| Unmanaged Switches | nichts zu lesen | – |

### SNMPv3

Benutzer, Authentifizierung (MD5, SHA-1, SHA-256) und Verschlüsselung (DES, AES-128), nach
RFC 3414, 3826 und 7860, ohne Fremdbibliothek. Eintragen lässt sich ein Benutzer für alle
Geräte (Befunde › Zugänge – der Scan probiert ihn bei Infrastruktur, die auf keine Community
antwortet) oder für ein einzelnes Gerät in dessen Details.

Scheitert die Anmeldung, nennt das Gerät den Grund, und die App gibt ihn weiter: Benutzer
unbekannt, Authentifizierung abgelehnt (Passwort oder Verfahren), Entschlüsselung
fehlgeschlagen, Zugriff verweigert (meist: Verschlüsselung verlangt oder keine Lese-Ansicht).
Noch nicht unterstützt: AES-192/256 (Cisco-Erweiterung) und SHA-224/384/512.

Die Tests laufen gegen einen echten Net-SNMP-Agenten mit je einem Benutzer pro Kombination
(`android/ci/snmpd-test.conf`), lokal und in der CI.

### UniFi-Controller

UniFi gibt die Port-Zuordnung über SNMP kaum heraus, der Controller kennt sie genau. Die App
meldet sich an UniFi OS an (Dream Machine, Cloud Gateway, Cloud Key Gen2, Express; Anmeldung
unter `/api/auth/login`) oder am klassischen Network-Controller (`:8443`, `/api/login`) und liest
nur: Standorte, Geräte mit Port-Tabelle, Clients, Netzwerke und Port-Profile. Daraus entstehen
je Port: Status, Geschwindigkeit, natives VLAN, getaggte VLANs, angeschlossene Clients und
Nachbar-Geräte (Access Points, weitere Switches, Uplink). WLAN-Clients bekommen in den
Gerätedetails ihren Access Point, die SSID und das VLAN.

Nötig ist ein **lokales** Konto; UniFi-Cloud-Konten mit Zwei-Faktor gehen über diese
Schnittstelle nicht. Die Rolle „Nur ansehen" genügt.

Controller im LAN haben ein selbst ausgestelltes Zertifikat. Statt die Prüfung abzuschalten,
hält die App beim ersten Kontakt den SHA-256-Fingerabdruck fest, zeigt ihn an und verlangt
ihn für den Rest der Sitzung wieder. Ändert er sich, bricht die Verbindung ab.

### TP-Link Easy Smart

Easy-Smart-Switches wie der TL-SG105PE können **kein SNMP, kein LLDP und zeigen keine
MAC-Adresstabelle**. Was sie haben, ist eine Weboberfläche. Die App meldet sich dort an
(vorbelegt mit dem Werkspasswort) und liest: Modell und Firmware, Portstatus und
ausgehandelte Geschwindigkeit samt Duplex, 802.1Q- oder portbasierte VLANs mit PVID,
Paketzähler je Port mit Fehlerpaketen.

Daraus entstehen Befunde: **Werkspasswort aktiv** (hoch), **Verwaltung nur über HTTP**
(mittel), **Fehlerpakete an einem Port** (mittel, meist Kabel oder Duplex), **Halbduplex**
(mittel), **Port unter Gigabit** (niedrig, bei PCs, APs und Uplinks ein Kabelhinweis).

Die Seitennamen und Variablen stammen aus der Weboberfläche der TL-SG105E/108E-Familie; an
einem echten TL-SG105PE ist der Lesezugang noch nicht geprüft. PoE-Werte liest die App noch
nicht.

### Portsuche ohne MAC-Tabelle

Welches Gerät an welchem Port hängt, verrät ein Easy-Smart-Switch nicht. Die App findet es
trotzdem heraus, über die Paketzähler: Sie misst 1,5 s die Grundlast je Port, schickt dann
1 500 kleine UDP-Pakete an das Gerät (Port 9, „discard") und liest erneut. Der Port, dessen
Sendezähler um ungefähr so viele Pakete über die Grundlast steigt, ist der Weg zum Gerät.

Das ist eine Messung: Hängt hinter dem Port ein weiterer Switch oder ein Access Point, ist es
der Weg dorthin; liegt das Gerät in einem anderen Netz, läuft der Schwall über den Router.
Ist kein Port eindeutig (zu viel Verkehr), sagt die App das, statt zu raten. In den
Gerätedetails unter „An welchem Port?", sobald ein Easy-Smart-Switch angemeldet ist.

## Berechtigungen

| Berechtigung | Wofür | Wann |
| --- | --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Scan, eigene Netzdaten | immer, ohne Nachfrage |
| `NEARBY_WIFI_DEVICES` | Liste der Funknetze | ab Android 13, wird erfragt |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Liste der Funknetze | bis Android 12, werden erfragt |

Android gibt die Liste der Funknetze nur mit einer dieser Berechtigungen heraus. Die App leitet
daraus **keinen Aufenthaltsort** ab; sie liest nur, welche Access Points zu hören sind. Ab
Android 13 ist die Berechtigung mit `neverForLocation` gekennzeichnet.

Bis Android 12 werden beide Standortstufen angefragt, weil das System sonst keine Wahl zwischen
genau und ungefähr anbieten kann. Ab Android 10 genügt die ungefähre Stufe allein allerdings
nicht: Das System liefert dann eine leere Liste. Die App prüft das und meldet die fehlende
Berechtigung, statt einfach nichts anzuzeigen.

Der Grundriss wird über die **Systemauswahl für Bilder** geholt. Dafür braucht die App keine
Speicherberechtigung.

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
| AP-Zählung je Band und je physischem AP | fertig |
| Spektrum je Band (Kanäle) | fertig |
| WLAN-Scan-Drosselung mit Countdown statt Fehler | fertig |
| Gerätedetails mit MAC und Anschluss-Port | fertig |
| WLAN-Empfehlungen mit UniFi/Huawei-Bezug | fertig |
| Access Point orten: Nullmessung, Richtungspfeil, wärmer/kälter | fertig |
| Grundriss aus Foto, Messpunkte, Überlappungskarte | fertig |
| Grundriss selbst skizzieren, ARCore | offen |
| Geräteerkennung über Routing-Tabelle, SNMP, Hostname, Ports | fertig |
| SNMP-Zugänge pflegen und prüfen (SNMPv2c, lesend) | fertig |
| Standard-Communities durchprobieren, Zugang je Gerät | fertig |
| SNMPv3 (MD5/SHA-1/SHA-256, DES/AES-128) | fertig |
| UniFi-Controller: Ports, VLANs, Clients je Port | fertig |
| TP-Link Easy Smart über die Weboberfläche | fertig, am Gerät ungeprüft |
| Portsuche über Paketzähler | fertig |
| Topologie-Baum aus echten Daten | fertig |
| Port- und VLAN-Zuordnung über Bridge-MIB, Q-BRIDGE und LLDP | fertig |
| SNMPv3 | offen |
| Geschwindigkeit: Antwortzeit, Schwankung, Verlust, Durchsatz | fertig |
| Sprachqualität geschätzt (E-Modell) | fertig |
| PDF-Bericht | fertig |
| Messung gegen den Wachtl-Server mit Anmeldung | offen |

---

## Raumaufzeichnung auf einem Grundriss

Der Tab **Plan** beantwortet die Frage, die sich am Bildschirm nicht beantworten lässt: **wo** im
Gebäude überlappen die Zellen. Dafür braucht es keinen Plan vom Kunden.

### Ablauf

1. **Bild wählen.** In gewerblichen Gebäuden hängen Flucht- und Rettungspläne an den Ausgängen und
   im Treppenhaus – fotografieren und auswählen. Ein Plan-PDF oder ein Ausdruck geht genauso.
   Die Auswahl läuft über die Systemauswahl, die App braucht dafür keinen Speicherzugriff.
2. **Entzerren.** Die vier Ecken des Plans antippen, im Uhrzeigersinn ab oben links. Das schräg
   aufgenommene Foto wird auf ein Rechteck gezogen. Ist das Bild schon gerade, überspringen.
3. **Maßstab.** Zwei Punkte mit bekanntem Abstand antippen und das Maß eingeben – eine Türbreite,
   eine Wand, eine abgeschrittene Strecke.
4. **Messen.** Durch die Räume gehen und jeweils antippen, wo man steht. Die App stößt dort einen
   WLAN-Scan an und speichert alle hörbaren Access Points mit ihrer Empfangsstärke.

### Was die Karte zeigt

Die Messpunkte lassen sich nach zwei Größen einfärben, jeweils für eine wählbare SSID:

| Darstellung | Bedeutung |
| --- | --- |
| **Überlappung** | Wie viele Access Points dieser SSID hier über −70 dBm zu hören sind. Grün bei einem, rot ab vier – das ist die Karte, die Roaming-Probleme sichtbar macht. |
| **Empfangsstärke** | Der stärkste Messwert dieser SSID an diesem Punkt. Zeigt Löcher in der Abdeckung. |

Der Plan lässt sich zoomen und verschieben, damit sich Messpunkte genau setzen lassen.

### Wo das gespeichert wird

Das entzerrte Bild als PNG und die Messpunkte als JSON im eigenen Speicher der App
(`filesDir/plans/`). Nichts davon verlässt das Gerät.

### Grenzen

- **Automatisch geht das nicht.** Android hat keine brauchbare Innenraum-Ortung: GPS fällt in
  Gebäuden aus, und eine Laufspur aus Schrittzähler und Kompass driftet, weil das Magnetfeld
  neben Stahlträgern, Kabeltrassen und Serverschränken unbrauchbar ist – also genau dort, wo
  gemessen wird. Deshalb tippt man den Standort selbst an.
- **Die Entzerrung ist eine Näherung.** Das Seitenverhältnis kommt aus den Mittelwerten der
  gegenüberliegenden Kanten, nicht aus einer Kamerakalibrierung. Für einen Grundriss reicht das,
  weil der Maßstab danach ohnehin an einer bekannten Strecke gesetzt wird.
- **Ein Messpunkt je Antippen.** Jeder Punkt kostet einige Sekunden, weil Android den Scan
  drosselt. Für einen Raum genügen meist zwei bis drei Punkte.

Für WLAN-Optimierung reicht eine Skizze mit den richtigen Räumen, den richtigen Türen und
Abständen auf etwa 10 % genau. Mehr Genauigkeit ändert an keiner Empfehlung etwas.

### Noch offen

- **Selbst skizzieren**, wenn gar kein Plan zu fotografieren ist: Räume als Polygone auf einem
  Raster, Längen per Laser-Entfernungsmesser oder abgeschritten.
- **Kamera mit ARCore**: Raumecken antippen, die App zieht das Polygon. Nur auf zertifizierten
  Geräten, braucht Licht und Struktur, und das Tracking reißt durch Türen und dunkle Flure ab –
  also raumweise, als Bequemlichkeit obendrauf.
- **Stockwerke** über den Luftdrucksensor trennen (erkennt einen Wechsel auf etwa ±1 m).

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
| `wifi/ScanBudget.kt` | Androids Scan-Drosselung nachrechnen |
| `ui/SpectrumScreen.kt` | Spektrum je Band |
| `ui/DeviceDetailScreen.kt` | Gerätedetails, MAC, Zugang je Gerät |
| `scan/SnmpAuth.kt`, `scan/Usm.kt` | SNMPv3: Zugangsdaten, Schlüssel, Signatur, Verschlüsselung |
| `unifi/Unifi.kt` | UniFi-Controller lesen |
| `easysmart/EasySmart.kt` | TP-Link Easy Smart über die Weboberfläche |
| `easysmart/PortFinder.kt` | Portsuche über Paketzähler |
| `ui/AccessForms.kt` | Eingaben für v3, UniFi, Easy Smart, Portsuche |
| `wifi/WifiAdvisor.kt` | die Empfehlungsregeln |
| `PlanViewModel.kt` | Schritte und Zustand der Grundriss-Erfassung |
| `plan/` | Grundriss: Entzerren, Messpunkte, Speicher |
| `ui/` | Theme, Bausteine und Screens |

Das Logo kommt aus [`brand/render.py`](../brand/render.py): das Zeichen steckt als Vektor in
`res/drawable/ic_launcher_foreground.xml`, die Kachel in `ic_launcher_background` (`#0060E0`).
