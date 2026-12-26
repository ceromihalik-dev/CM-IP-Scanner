# Prüfbericht für CM IP-Scanner 1.1.0

Stand 26. Dezember 2026 · Paket `de.cm.ipscanner` · Versionscode 2 · Mindest-API 26 · Ziel-API 37

## Installation und Scan

Die signierte Version 1.1.0 wurde mit dem Android-Paketmanager über die vorhandene Version 1.0.0 installiert. Der Android-8.1-Emulator (API 27, x86) bestätigte das Update ohne Deinstallation und startete die neue Oberfläche. In seinem isolierten WLAN prüfte die App 254 andere Hostadressen und fand den virtuellen Router. Die Info-Seite zeigte Ersteller, GitHub-Projekt, Changelog und PayPal-Schaltfläche.

## Updateprüfung

Zehn Prüfungen liefen mit unverändertem Update-Modul im Emulator. Das Testprogramm lieferte kontrollierte GitHub-Antworten und Test-APKs. Dabei verwendete die App die Android-Paketprüfung des Emulators. Das Testprogramm wurde anschließend entfernt.

| Prüffall | Ergebnis |
| --- | --- |
| Installierte 1.0.0 als Referenz | erkannt |
| Aktuelles JSON mit passender Testversion | erkannt und APK akzeptiert |
| Stabiles GitHub Release mit passender Testversion | erkannt und APK akzeptiert |
| Falsche SHA-256-Prüfsumme | abgewiesen |
| Gleichnamige APK mit fremdem Zertifikat | abgewiesen |
| Alte Version oder unpassender Versionscode | abgewiesen |
| GitHub-Vorabversion | ignoriert |

Die APKs beider veröffentlichten Stände wurden getrennt mit apksigner und zipalign geprüft. Die Signaturen v2 und v3 sind gültig. SHA-256 des gemeinsamen Testzertifikats ist `7bcca5d94c926b0150a523eb1d32d53072b5637c7268f2f504400010bca5092e`.

## Weitere Prüfungen

- Java-Tests für IPv4-Adressbereiche, DNS-Auswertung, Abbruch, Fehlersituationen, CSV sowie 50 Prüfungen der Update-Regeln bestanden.
- Sechs Displaygrößen in Chromium einschließlich Querformat geprüft. Die Android-Schnittstelle war simuliert. Navigation, Designwechsel, Suche, Kopierbefehl, Start, Stopp, Export, Erstellerlinks, Changelog, Updatezustände und Eingabesperren bestanden. Es wurde keine Zahlung ausgelöst.
- `python tests/check_distribution.py` kontrolliert die Verknüpfung zwischen Versionsdatei, Prüfsummenliste, APK, Signatur und eingebetteter Oberfläche mit den Android-Bauwerkzeugen.
- [Prüfsummen der APKs](../APK/SHA256SUMS.txt) und [Prüfbericht der Vorversion](Pruefbericht-1.0.0.md)

## Live-Abruf von GitHub

Nach dem Upload wurden [die Versionsdatei](../update.json) und die APK öffentlich per HTTPS geladen. Beide stimmten bytegenau mit den geprüften Dateien überein. Das GitHub-Verzeichnis enthielt alle 44 Projektdateien.

Ein separater Test auf dem Build-Rechner führte die kompilierten Java-Methoden der App für Versionsprüfung, URL-Auswahl und Abruf aus. Er nutzte die Zertifikate der Testumgebung und eine lokale JSON-Laufzeit. Der Test erkannte 1.1.0 als neuer gegenüber 1.0.0, verneinte ein weiteres Update gegenüber 1.1.0 und bestätigte die Prüfsumme der heruntergeladenen 57.958 Byte.

Im isolierten Android-Emulator war die externe DNS-Auflösung nicht verfügbar. Der Live-Abruf in der App zeigte die entsprechende Fehlermeldung. Die Paket- und Signaturprüfung auf Android und der Live-Abruf auf dem Build-Rechner wurden daher getrennt getestet.

## Testgrenzen

Der Android-Installer wurde für den Wechsel über ADB aufgerufen. Die komplette Installation einer späteren Version aus der App heraus inklusive Gerätefreigabe wurde nicht durchgespielt. Ein physisches Smartphone, der Berechtigungsdialog unter Android 17, ein realer Heimrouter und die zeitversetzte Zustellung nach sechs Stunden wurden nicht geprüft. Für die APK kam der Direktbau über build.py zum Einsatz. Der alternative Gradle-Bauweg wurde nicht ausgeführt.
