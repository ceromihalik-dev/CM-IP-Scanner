# CM IP-Scanner 1.0.0

Android-App für das eigene WLAN. Sie zeigt die IPv4-Adresse des Smartphones und das von Android gemeldete Standardgateway an. Ein Scan fragt die anderen Adressen des angezeigten Bereichs per ICMP-Echo ab. Die Trefferliste ist numerisch nach IP sortiert.

## Installieren und scannen

1. Öffne die APK auf einem Smartphone mit Android 8.0 oder neuer. Die APK ist mit einem eigenen Testzertifikat signiert.
2. Verbinde dich mit einem WLAN, das du prüfen darfst. Öffne **CM IP-Scanner** und vergleiche die angezeigte eigene IP und den Suchbereich.
3. Tippe auf **Scan starten**. Auf Android 17 und neuer fordert die App bei Bedarf den lokalen Netzwerkzugriff an. Bei einer Ablehnung führt der Link unter dem Scan-Knopf zu den App-Einstellungen.
4. Eine Zeile steht für eine IP, von der eine passende Ping-Antwort eingetroffen ist. Die Zeit rechts zeigt die Dauer bis zur Antwort. Ein Router in der Kopfzeile ist eine Angabe aus der Netzwerkkonfiguration. In der Ergebnisliste erscheint er nur nach eigener Antwort.

Das Kopiersymbol übernimmt eine einzelne IP. Auch die Felder **Eigene IP** und **Router** lassen sich antippen. Die Lupe filtert nach IP und Namen. Mit dem Pfeil nach unten speicherst du alle Treffer des aktuellen Durchgangs als CSV, unabhängig vom Suchfilter. Du wählst den Speicherort im Android-Dialog. Das Format ist UTF-8 mit BOM, Semikolon als Feldtrenner und Dezimalkomma.

**Scan stoppen** lässt die bisher empfangenen Treffer stehen. Verlässt du die App, stoppt ein laufender Scan ebenfalls. Bei einem Wechsel des Netzwerks werden die bisherigen Ergebnisse verworfen.

## Einstellungen oben rechts

- **Länger auf Antwort warten** erhöht das Zeitlimit pro Ziel von 680 auf 1.500 Millisekunden. In einem typischen /24 mit wenigen Antworten dauert die Standardsuche rund 15 Sekunden, die längere Suche etwa eine halbe Minute. Die tatsächliche Zeit hängt vom Gerät und dem WLAN ab.
- **Gerätenamen abfragen** ist anfangs ausgeschaltet. Ist der Router als DNS-Server eingetragen, befindet er sich im Suchbereich und ist kein privates DNS aktiv, fragt die App für antwortende IPs beim Router nach einem PTR-Eintrag. Der Router muss lokale Namen kennen. DNS-Namen sind Hinweise und können veraltet sein. Es gibt keine Abfrage bei einem externen Ersatzdienst.

## Grenzen

- Nur private IPv4-Netze aus 10.0.0.0/8, 172.16.0.0/12 und 192.168.0.0/16. Die App verwendet nur WLAN. Sie startet keine Suche über ein aktives Standard-VPN, Mobilfunk oder IPv6.
- In größeren WLANs wird nur der /24-Block mit der eigenen Adresse erfasst. Kleinere Subnetze werden berücksichtigt. Die tatsächliche Netzadresse und Broadcastadresse werden ausgenommen. Bei /31 sind beide Adressen nutzbar. Bei /32 gibt es keine weiteren Teilnehmer. Das Smartphone erscheint oben und wird nicht selbst angepingt.
- Im Ruhemodus, bei ausgeschalteten Ping-Antworten, bei einer Firewall oder in isolierten Gastnetzen können Geräte fehlen. **Eine fehlende Antwort beweist nicht, dass die IP frei ist.** Für feste IP-Vergaben auch die Adressvergabe und Reservierungen des Routers prüfen.
- Der Scan prüft die Erreichbarkeit mit einem einzelnen Ping pro Ziel. Es gibt keine Portabfragen, Geräteidentifikation über MAC-Adressen oder Zugriffe auf Anmeldedaten.

## Daten und Berechtigungen

Die drei deklarierten Berechtigungen sind INTERNET für die Netzwerksockets, ACCESS_NETWORK_STATE für das Erkennen der Verbindung und ACCESS_LOCAL_NETWORK für den lokalen Zugriff auf Android 17 und neuer. Die App fragt weder GPS noch Kontakte oder einen allgemeinen Speicherzugriff ab. Es gibt keine Konten, Werbenetzwerke oder Analysebibliotheken. Im privaten App-Speicher verbleiben nur die beiden Einstellungen. Die Ergebnisliste bleibt im Arbeitsspeicher. Zwischenablage und exportierte Dateien verwaltet das Betriebssystem.

## Projekt selbst bauen

Im Unterordner mit den Projektdateien liegt der komplette Quellcode. Das Android-Paket heißt `de.cm.ipscanner`. Die Java-Klassen übernehmen WLAN-Auswahl, Berechtigungen, Ping, Namensabfrage, Export und Lebenszyklus. Die eingebettete Oberfläche liegt in `app/src/main/assets/screen.html`. Ihr WebView ist auf die lokale Seite beschränkt und lädt keine Seiten aus dem Netz. Die App verwendet keine zusätzlichen Laufzeitbibliotheken.

### Geprüfter Direktbau

Benötigt werden Python 3, ein JDK 17 oder 21, die Android-SDK-Plattform 37.0 und Android Build-Tools 37.0.0. Setze ANDROID_HOME auf den SDK-Ordner und JAVA_HOME auf das JDK oder stelle java und keytool im PATH bereit. Wechsle in das Verzeichnis von build.py.

```text
python build.py --test-only
python build.py
```

Der zweite Aufruf führt die Java-Tests aus, baut die APK, richtet sie aus und prüft die Signatur. Die fertige Datei liegt unter `build/direct/CM-IP-Scanner-1.0.0.apk`. Der Direktbau braucht nach Installation der Werkzeuge keine Internetverbindung.

Beim ersten Direktbau entsteht im eigenen Benutzerordner unter `.cm-ip-scanner` ein lokales Testzertifikat samt Kennwortdatei. Bewahre beide vertraulich auf. Das Archiv enthält keinen privaten Signaturschlüssel. Ein selbst gebautes Paket hat daher eine andere Signatur als die mitgelieferte APK. Android lässt es nicht als Update über die mitgelieferte APK installieren. Eine Deinstallation entfernt die gespeicherten Einstellungen.

### Android Studio

Öffne den Projektordner mit `settings.gradle.kts`. Enthalten sind der Gradle Wrapper 9.4.1 und eine Konfiguration für das Android Gradle Plugin 9.2.0. Die erste Synchronisation lädt die Gradle-Abhängigkeiten. Windows-Befehl für eine lokale Debug-APK ist `gradlew.bat :app:assembleDebug`. Unter Linux und macOS verwende `./gradlew :app:assembleDebug`. Der Gradle Wrapper ist unter der Apache-Lizenz 2.0 enthalten. Die Lizenz liegt im Ordner gradle.

### Oberflächentests

`tests/ui_test.py` benötigt Python mit Playwright und Chromium. Optional zeigt CHROMIUM_BIN auf die ausführbare Chromium-Datei. Der Test lädt die echte Oberfläche mit simulierten Zuständen und legt Prüfaufnahmen in `build/screens` ab. Weder Testdaten noch Prüfaufnahmen sind in der APK enthalten.

Zur Android-Berechtigung siehe [Android Developers](https://developer.android.com/privacy-and-security/local-network-permission).
