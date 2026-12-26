# CM IP-Scanner 1.0.0

Prüfstand vom 26. Dezember 2026 für das Paket `de.cm.ipscanner`, Versionscode 1, Android-API 26 bis Ziel-API 37.

## Ergebnisse auf Android

Die beiliegende APK wurde in einem isolierten Android-8.1-Emulator (API 27, x86, 360 dp Breite) installiert und gestartet. Sämtliche Netzwerkprüfungen liefen im virtuellen WLAN des Emulators.

| Prüfung | Beobachtung |
| --- | --- |
| Netzwerk erkannt | Eigene IP 192.168.232.2, Router 192.168.232.1, WLAN 192.168.232.0/21 |
| Auswahl im größeren Netz | Suchbereich 192.168.232.0/24 mit 254 anderen Hostadressen. Die Endung .255 ist hier keine Broadcastadresse des /21. |
| Voller Durchlauf | 254 von 254 geprüft, virtueller Router erkannt, Geräteliste numerisch sortiert |
| CSV-Export | Dateiauswahl geöffnet und Datei in Downloads gespeichert. Adresse des Routers, Routerkennzeichnung und Antwortzeit 3,021 ms passen zur Anzeige von 3,0 ms. |
| Abbruch bei erneutem Scan | Nach 236 von 254 Prüfungen gestoppt. Bisheriger Treffer blieb sichtbar. |

Im ersten Testaufbau blockierte Android eine zusätzliche Bindung an die eigene IP-Adresse. Das fertige Paket nutzt nur die Bindung an das WLAN über die Android-Netzwerk-API. Mit dieser Fassung liefen die oben genannten Prüfungen.

## Automatische Prüfungen

| Bereich | Ergebnis |
| --- | --- |
| IPv4, Präfixe /0 bis /32, Sortierung und ungültige Adressen | 15.158 Einzelprüfungen bestanden |
| DNS-PTR-Antworten, fehlerhafte Pakete und Namenssyntax | 137 Einzelprüfungen mit synthetischen Daten bestanden |
| Ablauf, Zeitüberschreitungen, Abbruch, Berechtigungsfehler | 39 Einzelprüfungen mit simulierten Antworten bestanden |
| CSV | Sollvergleich für Dezimalkomma, Leerwerte und unerwünschte Sonderzeichen bestanden |
| Oberfläche | Sechs Displaygrößen in Chromium einschließlich Querformat geprüft. Die Android-Schnittstelle wurde simuliert. Suche, Kopierbefehl, Start, Stopp, Exportbefehl, Einstellungen und Fehleranzeigen geprüft. |
| Build | Direktbau mit Java 21, Android-Plattform 37.0 und Android Build-Tools 37.0.0 bestanden |
| Paket | ZIP-Struktur, Manifest, eingebettete Oberfläche, Ausrichtung und Signaturen v2/v3 geprüft |

## Offene Praxistests

Ein physisches Smartphone, das WLAN des Nutzers und der Berechtigungsdialog unter Android 17 wurden nicht getestet. Die DNS-Auswertung wurde mit Testdaten geprüft. Die Antwort eines realen Heimrouters hängt von seiner Konfiguration ab. Der direkte Bauweg mit build.py wurde verwendet. Der alternative Gradle-Bauweg wurde nicht ausgeführt.

## Identifikation

APK mit eigener Testsignatur, 41.574 Byte.

SHA-256 der APK

```text
89b3424b0e3678e22e8941332526bc6a37b86df6ae8bd9801faed49d80ef5588
```

SHA-256 des Signaturzertifikats

```text
7bcca5d94c926b0150a523eb1d32d53072b5637c7268f2f504400010bca5092e
```
