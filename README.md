# CM IP-Scanner

**Version 1.1.0 für Android ab 8.0** · Entwickelt von [C. Mihalik](https://github.com/ceromihalik-dev)

[Android-App herunterladen](https://github.com/ceromihalik-dev/CM-IP-Scanner/raw/refs/heads/main/APK/CM-IP-Scanner-1.1.0.apk) · [Changelog](CHANGELOG.md) · [Prüfbericht](PRUEFBERICHT.md) · [SHA-256](APK/SHA256SUMS.txt)

CM IP-Scanner zeigt die IP-Adresse deines Smartphones und den Router an. Mit **Scan starten** findest du Geräte, die im lokalen WLAN auf Ping antworten. Die Liste enthält IPv4-Adressen und Antwortzeiten, auf Wunsch auch die beim Router hinterlegten Gerätenamen.

<p>
<img src="docs/Scanner.png" alt="Startseite mit WLAN und eigener IP" width="252">
<img src="docs/Info.png" alt="Ersteller, Projekt und Unterstützung" width="252">
</p>

## Installation

Öffne die APK auf dem Smartphone und bestätige die Android-Installation. Version 1.0.0 enthält noch keine Updateprüfung. Installiere 1.1.0 einmal direkt über die vorhandene App. Die hier angebotenen APKs beider Versionen tragen dieselbe Testsignatur.

Auf Android 17 fragt die App bei Bedarf nach dem Zugriff auf Geräte in der Nähe. Für das Scannen brauchst du keine Standortfreigabe. Verwende die App nur in Netzen, die du prüfen darfst.

## Bedienung

| Bereich | Funktionen |
| --- | --- |
| Scanner | Start und Stopp, numerisch sortierte Treffer, Suche nach IP oder Name, Kopieren und CSV-Export |
| Updates | GitHub-Prüfung, Updatehinweise, Download, Freigabe zur Installation und Changelog |
| Einstellungen | Helles oder dunkles Design, WLAN-Einstellungen, längere Wartezeit und optionale Namensabfrage |
| Info | Ersteller, GitHub-Profil, Projektseite, Changelog und freiwillige Spende |

Tippe oben auf die eigene IP oder die Routeradresse, um sie zu kopieren. Der Router in der Kopfzeile stammt aus der Netzwerkkonfiguration. In der Ergebnisliste erscheint er nur nach eigener Antwort.

Der Pfeil nach unten exportiert alle Treffer des Durchlaufs, auch wenn ein Suchfilter aktiv ist. Du wählst das Ziel im Android-Dateidialog. Die CSV nutzt UTF-8 mit BOM, Semikolon als Feldtrenner und Dezimalkomma.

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
- Der Scan bleibt im eigenen /24-Bereich. Kleinere Subnetze werden berücksichtigt. Bei /31 sind beide Adressen nutzbar, bei /32 gibt es keine weiteren Teilnehmer. Das Smartphone wird nicht selbst angepingt.
- Pro Adresse wartet die App standardmäßig 680 Millisekunden. Mit **Länger auf Antwort warten** sind es 1,5 Sekunden. Firewalls, Ruhemodus und Gastnetz-Isolation können Geräte verbergen. Eine fehlende Antwort beweist nicht, dass die Adresse frei ist.
- **Gerätenamen abfragen** ist anfangs ausgeschaltet. Ein lokaler PTR-Abruf erfolgt nur für antwortende Adressen, wenn der Router als DNS-Server im Suchbereich liegt und kein privates DNS aktiv ist. Namen können fehlen oder veraltet sein.
- Die Ergebnisliste bleibt im Arbeitsspeicher. Nur durch Kopieren oder Export gibst du Ergebnisse an die Zwischenablage bzw. den ausgewählten Speicherort weiter. Es gibt keine Tracking-Bibliotheken und kein Konto.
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
