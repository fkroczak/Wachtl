# Handbuch: WLAN-Empfehlungen der Android-App

Dieses Handbuch erklärt, **was die App misst, wie sie es deutet und welche Stellschraube in UniFi
bzw. Huawei dazugehört**. Es richtet sich an Consultants, die vor Ort stehen und dem Kunden eine
begründete Empfehlung geben müssen.

> Die **Namen der Einstellungen** sind in beiden Welten über Jahre stabil, die **Menüwege ändern
> sich** mit jeder größeren Version von UniFi Network bzw. iMaster NCE-Campus. Im Zweifel nach dem
> hier genannten Begriff suchen statt nach dem Pfad.

Die Regeln stecken in `android/app/src/main/java/de/wachtl/scan/wifi/WifiAdvisor.kt`.
Jede Empfehlung in der App nennt immer drei Dinge: **Gemessen** (die Rohwerte), **Empfehlung**
(was zu tun ist) und **UniFi / Huawei** (wo es eingestellt wird).

---

## 1. Wie die App misst

| Wert | Woher | Grenze |
| --- | --- | --- |
| Empfangsstärke (RSSI) in dBm | WLAN-Scan je BSSID | – |
| Kanal, Frequenz, Kanalbreite | WLAN-Scan | – |
| Verschlüsselung, 802.11r (FT) | Fähigkeiten im Beacon | 802.11k/v stehen nicht im Beacon |
| Access Points je SSID | BSSIDs nach SSID gruppiert | – |
| Funkmodul | erste fünf Byte der BSSID | Heuristik, stimmt bei den meisten Herstellern |

**Wichtig:** Die App misst an **einem Punkt**. Ein Messpunkt sagt nichts über die Abdeckung einer
Fläche. Für eine belastbare Aussage an mehreren Stellen messen – mindestens dort, wo gearbeitet und
telefoniert wird.

**Was die App nicht sieht:** die Sicht des APs auf den Client (Uplink), die tatsächliche
Kanalauslastung in Prozent, 802.11k/v, Clientzahl je AP und die Sendeleistung des APs. Diese Werte
stehen im Controller – UniFi Network bzw. iMaster NCE-Campus – und gehören in die Bewertung dazu.

---

## 2. dBm richtig deuten

Der RSSI ist negativ: **näher an 0 ist besser**. −60 dBm ist deutlich besser als −80 dBm.
Die Skala ist logarithmisch: **jede 3 dB weniger halbiert die Empfangsleistung.**

| Bereich | Deutung | Was das heißt |
| --- | --- | --- |
| −40 und stärker | sehr stark | Direkt unterm AP normal. Flächig = Sendeleistung zu hoch. |
| −41 bis −60 | sehr gut | Volle Datenrate, hohe Modulation möglich. |
| −61 bis −67 | gut | **Zielwert für den Zellrand**, trägt auch Sprache. |
| −68 bis −75 | brauchbar | Daten ja, Sprache wird knapp. |
| −76 bis −85 | schwach | Abdeckung reicht nicht sicher. |
| schwächer als −85 | unbrauchbar | Verbindung bricht ab oder kommt nicht zustande. |

### Der häufigste Denkfehler: „mehr Leistung hilft"

Nein. Eine WLAN-Verbindung hat **zwei Richtungen**. Der AP sendet mit 20 dBm oder mehr, ein Handy
nur mit etwa 13–15 dBm. Dreht man die AP-Leistung hoch, **hört der Client den AP** – der AP hört
den Client aber weiterhin schlecht. Ergebnis: volle Balken, trotzdem Abbrüche.

Richtig ist: **AP näher setzen oder einen zusätzlichen AP** vorsehen, und die Leistung so wählen,
dass sie ungefähr zur Sendeleistung der Clients passt.

### Warum zu starke APs schaden

- Die Zelle wird größer, als sie sein soll, und überlappt die Nachbarzelle.
- Clients bleiben an einem weit entfernten AP kleben (**Sticky Client**), weil er noch „gut genug"
  klingt, obwohl ein näherer AP besser wäre.
- Mehr APs hören sich gegenseitig, teilen sich dieselbe Sendezeit und bremsen sich aus.

---

## 3. Die Regeln im Einzelnen

### 3.1 Zellen überlappen zu stark · `overlap`

**Auslöser:** Mindestens **3 eigene Access Points** derselben SSID sind an diesem Punkt
stärker als **−70 dBm**.

**Warum das ein Problem ist:** Alle hörbaren APs auf demselben Kanal teilen sich die Sendezeit.
Clients wechseln zudem ohne Not hin und her, weil mehrere APs gleich attraktiv wirken.

**Empfehlung:** Sendeleistung senken, bis am Zellrand etwa **−67 dBm** ankommen. Auf 2,4 GHz
stärker senken als auf 5 GHz, weil 2,4 GHz weiter trägt – sonst hängen Clients auf dem langsameren
Band fest.

| | Wo |
| --- | --- |
| **UniFi** | `Devices → AP → Settings → Radios → Transmit Power`: von `Auto` auf `Medium` oder `Low`, bei Bedarf `Custom` in dBm. 2,4 GHz typisch zwei Stufen unter 5 GHz. |
| **Huawei** | Radio-Profil des APs (2G- bzw. 5G-Radio): Sendeleistung **fest** setzen statt Automatik. Läuft `Radio Calibration` (RRM), dort die Leistungsober- und -untergrenze eingrenzen, sonst dreht die Automatik wieder hoch. |

---

### 3.2 Ständiges Umbuchen · `pingpong`

**Auslöser:** Die zwei stärksten eigenen APs liegen **weniger als 6 dB** auseinander.

**Warum:** Der Client entscheidet selbst, wann er wechselt. Sind zwei APs fast gleich laut, springt
er zwischen beiden hin und her. Jeder Wechsel kostet Zeit – hörbar als Aussetzer im Telefonat, als
Hänger bei RDP oder Citrix.

**Empfehlung:** Zwei Maßnahmen zusammen:

1. **Mindest-Empfangsstärke** auf etwa **−75 dBm** setzen. Der AP weist Clients ab bzw. trennt sie,
   die darunter liegen – sie suchen sich dann den näheren AP.
2. **Sendeleistung senken**, bis zwischen benachbarten Zellen wieder mehr als 6 dB liegen.

Die Mindeststärke allein reicht nicht: Wenn die Zellen zu groß sind, kommt der Client danach sofort
wieder zurück.

> Die Mindeststärke **nicht zu hoch** ansetzen. Bei −65 dBm fliegen Clients an jeder Zellgrenze raus,
> auch wenn es dort keinen besseren AP gibt. −75 dBm ist ein guter Startwert, dann in 5-dB-Schritten
> nachziehen.

| | Wo |
| --- | --- |
| **UniFi** | `Settings → WiFi → <Netz> → Advanced → Minimum RSSI` aktivieren, Wert etwa `−75`. Dazu `Devices → AP → Settings → Radios → Transmit Power` reduzieren. |
| **Huawei** | **Smart Roam** einschalten (Sticky-Client-Vermeidung) und die Roaming-Schwelle auf etwa **−75 dBm** setzen. Dazu die Sendeleistung im Radio-Profil reduzieren. |

---

### 3.3 Fast Roaming bei überlappenden Zellen · `ft`

**Auslöser:** Regel `pingpong` greift **und** das Netz kündigt **802.11r** an (Kennung `FT/` in den
Fähigkeiten des Beacons).

**Warum:** 802.11r (Fast Transition) macht den Wechsel *schneller*, aber nicht *seltener*. Bei zu
großen Zellen bleibt die Ursache bestehen. Zusätzlich gibt es Altgeräte – ältere Handscanner,
VoIP-Telefone, Medizin- und Industriegeräte –, die sich an 802.11r verschlucken und die Verbindung
beim Wechsel ganz verlieren.

**Empfehlung:** Erst die **Zellgrößen** korrigieren (3.1 und 3.2). Treten danach immer noch
Abbrüche bei bestimmten Gerätetypen auf, **802.11r testweise abschalten** und **802.11k/v aktiv
lassen** – die helfen dem Client bei der Wahl des nächsten APs, ohne die Anmeldung zu verändern.

| | Wo |
| --- | --- |
| **UniFi** | `Settings → WiFi → <Netz> → Advanced`: `Fast Roaming` (802.11r) **aus**, `BSS Transition` (802.11v) **an**. |
| **Huawei** | 802.11r im WLAN-/Sicherheitsprofil abschalten, 802.11k und 802.11v aktiv lassen. |

> **Reihenfolge wichtig:** 802.11r nicht als Erstes abschalten. In einem sauber geplanten Netz mit
> WPA2-Enterprise beschleunigt es den Wechsel spürbar. Es ist der Kandidat für den Fall, dass
> einzelne Gerätetypen zicken – nicht die Standardmaßnahme.

---

### 3.4 Abdeckung zu schwach · `coverage`

**Auslöser:** Eigene Empfangsstärke **schwächer als −75 dBm**.

**Empfehlung:** AP näher setzen oder zusätzlichen AP vorsehen – **nicht** die Leistung hochdrehen
(siehe Abschnitt 2). Für Sprache am Zellrand −67 dBm anpeilen.

| | Wo |
| --- | --- |
| **UniFi** | Zusätzlichen AP einplanen. Vorher in `Clients` die Empfangsstärke betroffener Geräte über die Zeit gegenprüfen. |
| **Huawei** | Zusätzlichen AP einplanen, danach `Radio Calibration` einmal neu laufen lassen. |

---

### 3.5 Signal sehr stark · `too-strong`

**Auslöser:** Eigene Empfangsstärke **stärker als −40 dBm**.

Direkt unter dem AP ist das normal und kein Befund. Misst man das jedoch **im ganzen Raum oder im
Nachbarraum**, ist die Zelle zu groß. Dann wie 3.1 verfahren.

---

### 3.6 Nur 2,4 GHz · `no-5ghz`

**Auslöser:** Die eigene SSID ist hier **ausschließlich auf 2,4 GHz** zu hören.

**Warum:** 2,4 GHz hat in Europa nur **drei überschneidungsfreie Kanäle** (1, 6, 11), ist von
Nachbarn, Bluetooth, Funkmäusen und Mikrowellen belegt und bietet deutlich weniger Durchsatz.

**Empfehlung:** 5 GHz mit **derselben SSID** aktivieren und **Band Steering** einschalten; 2,4 GHz
bleibt für Altgeräte und IoT.

| | Wo |
| --- | --- |
| **UniFi** | `Settings → WiFi → <Netz>`: beide Bänder aktivieren, `Band Steering` einschalten. |
| **Huawei** | SSID auch auf dem 5-GHz-Radio ausstrahlen, `Band Steering` im WLAN-Profil einschalten. |

> Getrennte SSIDs je Band (`Netz` und `Netz-5G`) sind die schlechtere Lösung: Der Client wechselt
> dann nie selbstständig und bleibt auf dem Band, mit dem er sich zuerst verbunden hat.

---

### 3.7 40 MHz auf 2,4 GHz · `width24`

**Auslöser:** Ein eigener AP funkt auf 2,4 GHz mit **40 MHz oder mehr**.

**Warum:** 40 MHz belegt zwei der drei nutzbaren Kanäle. Das stört jeden Nachbarn und bringt in der
Praxis kaum Mehrdurchsatz, weil die Störungen den Gewinn auffressen.

**Empfehlung:** Auf **20 MHz** stellen.

| | Wo |
| --- | --- |
| **UniFi** | `Devices → AP → Settings → Radios → 2,4 GHz Channel Width` auf `20 MHz`. |
| **Huawei** | 2G-Radio-Profil: Kanalbandbreite auf `20 MHz`. |

Auf **5 GHz** gilt das Gegenteil mit Maß: 80 MHz ist der übliche Startwert. Bei vielen APs auf
engem Raum oder vielen Fremdnetzen auf **40 MHz** reduzieren – lieber mehr saubere Kanäle als
wenige breite.

---

### 3.8 2,4 GHz außerhalb von 1, 6 und 11 · `offgrid24`

**Auslöser:** Ein eigener 2,4-GHz-AP sendet auf einem anderen Kanal als 1, 6 oder 11.

**Warum:** Zwei APs auf **demselben** Kanal hören einander und teilen die Sendezeit ordentlich auf.
Zwei APs auf **teilweise überlappenden** Kanälen (z. B. 1 und 3) hören einander *nicht* sauber und
funken sich gegenseitig kaputt. **Teilüberlappung ist schlimmer als Gleichkanal.**

**Empfehlung:** Nur 1, 6 oder 11, fest eingestellt.

| | Wo |
| --- | --- |
| **UniFi** | `Devices → AP → Settings → Radios → 2,4 GHz Channel` fest auf 1, 6 oder 11. |
| **Huawei** | 2G-Radio-Profil: Kanal fest setzen oder die Kanalliste auf 1, 6, 11 begrenzen. |

---

### 3.9 Freierer Kanal verfügbar · `channel24`

**Auslöser:** Die App gewichtet alle gehörten 2,4-GHz-APs nach Empfangsstärke (ein naher Nachbar
stört mehr als ein ferner) und vergleicht die Last auf 1, 6 und 11. Liegt ein anderer Kanal
deutlich günstiger als der eigene, erscheint die Empfehlung.

**Empfehlung:** Eigenes 2,4-GHz-Netz fest auf den freieren Kanal legen, statt die Wahl der
Automatik zu überlassen. Die Automatik entscheidet oft nachts, wenn die Nachbarn ruhig sind.

| | Wo |
| --- | --- |
| **UniFi** | `Devices → AP → Settings → Radios → 2,4 GHz Channel`. |
| **Huawei** | 2G-Radio-Profil: Kanal fest setzen; alternativ `Radio Calibration` gezielt zur Arbeitszeit laufen lassen. |

---

### 3.10 Fremdnetze auf demselben Kanal · `neighbours`

**Auslöser:** Mindestens ein **fremder** AP auf demselben Kanal und Band wie ein eigener AP, mit
mindestens **−75 dBm**.

**Empfehlung:** Auf 5 GHz ist meist Platz – auf einen Kanal ohne starke Fremdnetze ausweichen. Auf
2,4 GHz bleibt nur 1, 6 oder 11: den am wenigsten belegten wählen und mehr Verkehr auf 5 GHz
bringen. Bei sehr vielen Nachbarn zusätzlich die Kanalbreite auf 5 GHz von 80 auf 40 MHz senken.

---

### 3.11 Zu viele SSIDs je Funkmodul · `ssid-overload`

**Auslöser:** **Vier oder mehr SSIDs** auf demselben Funkmodul (erkannt an den ersten fünf Byte der
BSSID).

**Warum:** Jede SSID sendet eigene Beacons, und zwar mit der **niedrigsten** aktiven Datenrate.
Vier SSIDs auf zwei Bändern sind acht Beacon-Ströme, die dauerhaft Sendezeit kosten – bei 2,4 GHz
schnell ein spürbarer Anteil.

**Empfehlung:** Auf **zwei bis drei SSIDs** reduzieren und die Netze über **VLANs** trennen statt
über weitere SSIDs. Typisch reichen: Mitarbeiter, Gast, IoT.

| | Wo |
| --- | --- |
| **UniFi** | `Settings → WiFi`: nicht benötigte Netze deaktivieren oder je AP-Gruppe einschränken. Trennung über `Networks`/VLAN. |
| **Huawei** | Nicht benötigte SSIDs aus dem VAP-Profil nehmen, Trennung über VLAN. |

Ergänzend hilft es, die **niedrigen Datenraten abzuschalten** (1/2/5,5/11 Mbit/s), damit Beacons
und Management-Frames schneller rausgehen. In UniFi unter `Settings → WiFi → <Netz> → Advanced`
als Datenraten-Steuerung, bei Huawei im Radio-Profil über die Basic/Supported Rates.

---

### 3.12 DFS-Kanal · `dfs`

**Auslöser:** Ein eigener AP sendet auf Kanal **52–144**.

**Warum:** Auf DFS-Kanälen hat Wetter- und Militärradar Vorrang. Erkennt der AP ein Radarsignal,
muss er den Kanal **sofort** räumen – für die Clients ein kurzer, unerklärlicher Abriss.

**Empfehlung:** DFS ist erlaubt und schafft dringend benötigten Platz, also nicht pauschal meiden.
Treten aber **kurze, unerklärliche Aussetzer** auf, zuerst auf **36–48** oder **149–165** wechseln,
um Radar als Ursache auszuschließen.

| | Wo |
| --- | --- |
| **UniFi** | `Devices → AP → Settings → Radios → Channel` fest auf 36–48 oder 149–165. |
| **Huawei** | Radio-Profil: Kanal fest setzen oder DFS-Kanäle aus der Kanalliste nehmen. |

---

### 3.13 Offenes WLAN · `open` und veraltete Verschlüsselung · `weak-crypto`

**Auslöser:** Ein Netz **ohne Verschlüsselung** mit mindestens −75 dBm, bzw. ein Netz mit **WEP**
oder **WPA (TKIP)**.

Offene Netze in Kundennähe sind oft **Wi-Fi Direct** eines Druckers oder ein vergessenes Gastnetz.
Beides gehört abgeschaltet. WEP und WPA mit TKIP sind nicht nur unsicher, sie **bremsen auch das
ganze Funkfeld**, weil TKIP die alten, langsamen Datenraten erzwingt.

| | Wo |
| --- | --- |
| **UniFi** | `Settings → WiFi → <Netz> → Security` auf WPA2 oder WPA3. Gastzugang über das Guest-Portal. |
| **Huawei** | Sicherheitsprofil des VAP auf WPA2-AES oder WPA3, TKIP entfernen. Gastzugang über das Portal. |

---

## 4. Reihenfolge beim Optimieren

Die Empfehlungen hängen zusammen. Bewährte Reihenfolge:

1. **Sicherheit** (3.13) – unabhängig von allem anderen, sofort.
2. **Kanäle und Bandbreite** sauber setzen (3.7, 3.8, 3.9) – kostet nichts, wirkt sofort.
3. **Sendeleistung** anpassen (3.1) – die eigentliche Ursache der meisten Roaming-Probleme.
4. **Mindeststärke** setzen (3.2) – erst **nach** Schritt 3, sonst wirft man Clients aus Zellen,
   zu denen es keine Alternative gibt.
5. **SSIDs aufräumen** (3.11).
6. **802.11r** nur anfassen, wenn nach 1–5 noch bestimmte Gerätetypen Probleme machen (3.3).
7. **Zusätzliche APs**, wenn die Abdeckung trotzdem nicht reicht (3.4).

Nach jedem Schritt **neu messen**, möglichst an denselben Punkten. Die App zeigt dieselben Werte
wieder an, sodass der Vorher-Nachher-Vergleich dokumentierbar ist.

---

## 5. Grenzen

- **Ein Messpunkt ist keine Ausleuchtung.** Für eine belastbare Aussage mehrere Punkte messen.
- **Android begrenzt WLAN-Scans** auf etwa vier in zwei Minuten. Die App liest deshalb zuerst die
  zuletzt bekannte Liste und stößt nur auf Tippen einen neuen Scan an.
- **Die Sicht des APs fehlt.** Clientzahl, Kanalauslastung in Prozent, Retries und die tatsächliche
  Sendeleistung stehen nur im Controller.
- **Die Erkennung des Funkmoduls** über die BSSID ist eine Heuristik. Sie stimmt bei UniFi und
  Huawei in aller Regel, kann bei anderen Herstellern danebenliegen.
- **802.11k und 802.11v** stehen nicht im Beacon und lassen sich von außen nicht sicher feststellen.
  Die App nennt sie nur als Empfehlung, prüft sie aber nicht.
