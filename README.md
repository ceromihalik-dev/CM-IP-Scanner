# CM IP-Scanner

**Version 1.2.0 für Android ab 8.0** · Entwickelt von [C. Mihalik](https://github.com/ceromihalik-dev)

[Android-App herunterladen](https://raw.githubusercontent.com/ceromihalik-dev/CM-IP-Scanner/main/APK/CM-IP-Scanner-1.2.0.apk) · [Changelog](CHANGELOG.md) · [Prüfbericht](PRUEFBERICHT.md) · [SHA-256](APK/SHA256SUMS.txt)

Mit **Scan starten** findest du im eigenen WLAN Geräte, die auf Ping antworten oder eine Webseite ankündigen. Über die Weltkugel öffnest du die bevorzugte Adresse im Browser. Über den Stern legst du Favoriten an.

<p>
<img src="docs/Scanner.png" alt="Geräteliste mit Webfilter und Favoriten" width="245">
<img src="docs/Geraetedetails.png" alt="CM DryVent mit Webadresse und ESP32-Modellhinweis" width="245">
<img src="docs/Router.png" alt="Routerdetails mit Mesh-Verknüpfung" width="245">
</p>

Die Abbildungen zeigen die eingebettete App-Oberfläche mit Beispieldaten.

## Installation

**Ab Version 1.1.0** öffnest du **Updates → Jetzt prüfen → Update herunterladen**. Falls Android die Installationsfreigabe verlangt, erlaube sie für CM IP-Scanner und wechsle zurück zur App. Wähle **Update installieren** und bestätige den Android-Dialog. Eine Deinstallation ist nicht nötig.

**Bei Version 1.0.0 oder zur Erstinstallation** öffne die oben verlinkte APK auf dem Smartphone. Alle drei angebotenen Versionen tragen dieselbe Testsignatur.

Auf Android 17 fragt die App bei Bedarf nach dem Zugriff auf Geräte in der Nähe. Für das Scannen brauchst du keine Standortfreigabe. Verwende die App nur in Netzen, die du prüfen darfst.

## Bedienung

| Bereich | Funktionen |
| --- | --- |
| Scanner | Start und Stopp, numerisch sortierte Treffer, Suche nach IP oder Name, Kopieren und CSV-Export |
| Gerätedetails | Webadressen, Modellhinweise, Favorit, eigener Name und Link zur Mesh-Übersicht am Router |
| Updates | GitHub-Prüfung, Updatehinweise, Download, Freigabe zur Installation und Changelog |
| Einstellungen | Helles oder dunkles Design, WLAN-Einstellungen, Webdienste, längere Wartezeit und optionale Namensabfrage |
| Info | Ersteller, GitHub-Profil, Projektseite, Changelog und freiwillige Spende |

Tippe oben auf die eigene IP oder die Routeradresse, um sie zu kopieren. Der Router in der Kopfzeile stammt aus der Netzwerkkonfiguration. Mit **Router & Mesh** kannst du ihn auch vor einem Scan öffnen, sofern seine IP im Suchbereich liegt.

### Geräte und Webseiten

- Tippe auf den Namen oder die IP für alle gemeldeten Adressen. **Web** filtert Geräte mit mindestens einer gemeldeten oder von dir eingetragenen Webadresse. Der Filter bestätigt weder die Erreichbarkeit noch eine Konfigurationsseite.
- Die Weltkugel verwendet zuerst deine eigene Adresse. Bei mehreren Meldungen hat HTTPS Vorrang vor HTTP. Nur der Browser lädt Webseiten und folgt eventuellen Weiterleitungen. Gib Zugangsdaten nur auf der erwarteten Seite ein.
- Fehlt ein Eintrag, kannst du in den Gerätedetails HTTP oder HTTPS von Hand öffnen. Mit **+** ergänzt du auch Geräte ohne Antwort. Eine eigene Adresse muss dieselbe IP enthalten, zum Beispiel `http://192.168.178.31:8080/start`. Ein Pfad wie `/start` verwendet HTTP. Keine Zugangsdaten oder privaten Sitzungsschlüssel in Adressen speichern.
- Geräte können einen Namen, ein Modell und einen Pfad melden. Aus Namen leitet die App Hinweise auf FRITZ!Box, FRITZ!Repeater, ESP32, ESP8266, CM DryVent, CM Radio und CM StepControl ab. Ein solches Merkmal ist keine sichere Identifizierung.
- **Router & Mesh → FRITZ!Box-Mesh öffnen** versucht den Pfad `/?lp=netMesh` am lokalen Router. Der Link setzt eine FRITZ!Box voraus. Wenn die Firmware die Startseite öffnet, wähle nach der Anmeldung **Heimnetz → Mesh** und dort den Repeater. Du kannst die passende Mesh-Adresse in den Details speichern. [FRITZ!-Anleitung](https://fritz.com/apps/knowledge-base/fritz-repeater-1200-ax/412_benutzeroberflache-des-fritz-repeaters-aufrufen)
- Gespeicherte Einträge ohne aktuelle Antwort sind mit **Gespeichert** markiert. Du kannst sie in den Gerätedetails über **Gespeicherte Angaben entfernen** löschen. Der aktuelle Scan bleibt davon unberührt.

Der Pfeil nach unten exportiert alle Treffer des Durchlaufs, auch wenn ein Suchfilter aktiv ist. Rein gespeicherte Einträge, Webadressen und eigene Namen bleiben außen vor. Bei Meldungen ohne Ping-Antwort bleibt die Zeit leer. Du wählst das Ziel im Android-Dateidialog. Die CSV nutzt UTF-8 mit BOM, Semikolon als Feldtrenner und Dezimalkomma.

**Scan stoppen** lässt die bisher empfangenen Treffer stehen. Verlässt du die App, stoppt ein laufender Scan ebenfalls. Bei einem Netzwerkwechsel werden bisherige Ergebnisse verworfen.

## Updates von GitHub

Die automatische Prüfung ist ab 1.1.0 aktiv. Sie läuft beim Start und in der geöffneten App etwa alle 15 Minuten. Unter **Updates** kannst du sie abschalten oder jederzeit **Jetzt prüfen** wählen.

**Im Hintergrund benachrichtigen** ist anfangs ausgeschaltet. Auf Wunsch plant Android ungefähr alle sechs Stunden eine Prüfung mit verfügbarer Netzwerkverbindung. Energiesparen und fehlender Internetzugang können sie verzögern. Für eine neue Version erscheint höchstens eine Benachrichtigung.

1. Öffne **Updates** und lies den Änderungstext.
2. Tippe auf **Update herunterladen**. Die App prüft die APK und verwirft unpassende Dateien.
3. Falls nötig, öffne die Installationsfreigabe für diese App in Android. Kehre zurück, tippe auf **Update installieren** und bestätige den Android-Dialog.

Das Update-Modul prüft den SHA-256-Wert, die Paketkennung, die Android-Mindestversion, eine höhere Versionsnummer und die Übereinstimmung des Signaturzertifikats. Kein Hintergrundjob installiert APKs. Die App gibt nur die geprüfte Datei vorübergehend zum Lesen an den Installer weiter.

## Reichweite und Datenschutz

- Die App prüft nur das verbundene WLAN und private IPv4-Adressen in 10.0.0.0/8, 172.16.0.0/12 oder 192.168.0.0/16. Über ein aktives Standard-VPN, Mobilfunk oder IPv6 erfolgen keine Scans.
- Die Ping-Ziele und die angezeigten Dienstadressen bleiben im eigenen /24-Bereich. Kleinere Subnetze werden berücksichtigt. Bei /31 sind beide Adressen nutzbar, bei /32 gibt es keine weiteren Teilnehmer. Das Smartphone wird nicht selbst angepingt.
- Pro Adresse wartet die App standardmäßig 680 Millisekunden. Mit **Länger auf Antwort warten** sind es 1,5 Sekunden. Firewalls, Ruhemodus und Gastnetz-Isolation können Geräte verbergen. Eine fehlende Antwort beweist nicht, dass die Adresse frei ist.
- **Gerätenamen abfragen** ist anfangs ausgeschaltet. Ein lokaler PTR-Abruf erfolgt nur für antwortende Adressen, wenn der Router als DNS-Server im Suchbereich liegt und kein privates DNS aktiv ist. Namen können fehlen oder veraltet sein.
- **Weboberflächen erkennen** ist standardmäßig aktiv. Android sucht über DNS-SD nach `_http._tcp` und `_https._tcp`. Die App fragt keine Webseiten ab und testet keine Portlisten. Sie verarbeitet bis zu 32 Dienstnamen je Typ und zeigt bis zu acht Adressen je Gerät. Multicast kann im WLAN blockiert sein. Auf älteren Systemen wird der Multicast-Empfang während der Suche ausdrücklich angefordert. Die Suche endet mit dem Scan und dauert bei aktivierter Websuche normalerweise mindestens 6,5 Sekunden.
- Die Scandaten bleiben im Arbeitsspeicher. Eigene Angaben und Favoriten speichert die App lokal nach Netzwerkbereich, Router-IP und Geräte-IP. Wenn andere WLANs dieselben Adressen nutzen oder DHCP Adressen neu vergibt, können diese Angaben zum falschen Gerät erscheinen. Prüfe deshalb vor der Anmeldung die Zuordnung.
- Zum Kopieren, Exportieren oder Öffnen im Browser wird die gewählte Information an die entsprechende App übergeben. Es gibt keine Tracking-Bibliotheken und kein Konto.
- Die Versionsprüfung sendet HTTPS-Anfragen an GitHub. GitHub sieht dabei wie bei jedem Abruf die öffentliche IP-Adresse. Lokale Scanergebnisse werden nicht übertragen. Die App speichert Einstellungen, die zuletzt gemeldete Version und vorübergehend eine heruntergeladene APK. Externe Links öffnen sich nur durch Antippen.
- Für die optionalen Hintergrundhinweise nutzt die App Android-Benachrichtigungen und einen über Neustarts gespeicherten Job. Die Berechtigung zum Anfordern einer Paketinstallation dient dem manuellen Update.

## Selbst bauen

Öffne das Projekt in Android Studio oder verwende den geprüften Direktbau mit Python 3, JDK 17 oder 21, Android-Plattform 37.0 und Android Build-Tools 37.0.0. Setze ANDROID_HOME auf den SDK-Ordner und JAVA_HOME auf das JDK oder stelle java und keytool im PATH bereit.

```text
python build.py --test-only
python build.py
```

Der zweite Aufruf führt Java-Tests aus, baut die APK und prüft Signatur und Ausrichtung. Die Datei entsteht unter `build/direct/`. Der Direktbau braucht nach Installation der Werkzeuge keine Internetverbindung. Bei der ersten Ausführung erzeugt er einen eigenen lokalen Testschlüssel im Benutzerordner unter `.cm-ip-scanner`. Bewahre Schlüssel und Passwortdatei vertraulich auf. Ein solcher Eigenbau mit anderer Signatur lässt sich nicht über die hier angebotene APK installieren.

Für die Android-Studio-Variante ist Gradle Wrapper 9.4.1 mit Android Gradle Plugin 9.2.0 enthalten. Verwende `gradlew.bat :app:assembleDebug` unter Windows oder `./gradlew :app:assembleDebug` unter Linux und macOS. Der Wrapper steht unter der [Apache-Lizenz](gradle/GRADLE-LICENSE.txt).

Die Java-Klassen übernehmen Netzwerkauswahl, Ping, Namensabfrage, Export, Updateprüfung und Lebenszyklus. Die eingebettete Oberfläche liegt in `app/src/main/assets/screen.html`. Ihr WebView lädt keine externen Seiten. Die optionalen UI-Tests in `tests/ui_test.py` benötigen Python mit Playwright und Chromium. CHROMIUM_BIN kann den Pfad zur Chromium-Datei setzen.

## Neue Versionen bereitstellen

Verwende stets denselben privaten Signaturschlüssel wie für die Installation auf den Zielgeräten. Er gehört niemals ins Repository. Erhöhe sowohl die dreiteilige Versionsnummer als auch den internen Versionscode in Gradle und build.py. Ergänze das Changelog in der App und in dieser Projektmappe.

Die App berücksichtigt zwei Veröffentlichungswege im öffentlichen Repository.

1. Lege die signierte Datei als `APK/CM-IP-Scanner-X.Y.Z.apk` ab. Aktualisiere [update.json](update.json) mit `versionName`, `versionCode`, `sha256` und `notes` sowie die Prüfsummenliste. Übernimm APK und Metadaten zusammen in den Branch main.
2. Alternativ veröffentliche ein stabiles GitHub Release mit Tag `vX.Y.Z`, exakt benannter APK und von GitHub geliefertem SHA-256-Digest. Eine Vorabversion oder ein Entwurf löst kein Update aus.

Die höhere passende Version hat Vorrang. Ein reiner Quellcode-Commit ohne neue Versionsdaten löst kein Update aus.

## Unterstützung

[♥ Projekt freiwillig über PayPal unterstützen](https://www.paypal.com/donate/?hosted_button_id=Y39Q96VMSJWG2)

Alle Funktionen sind unabhängig von einer Spende verfügbar.

© 2026 C. Mihalik
