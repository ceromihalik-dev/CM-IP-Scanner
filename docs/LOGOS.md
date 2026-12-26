# Hersteller und Gerätesymbole

Die Anzeige arbeitet offline. Die App verwendet Hinweise aus dem Namen, Modell, Dienstnamen, selbst vergebenen Namen und der Herstellerangabe des Routers, soweit diese vorliegen. Sie sendet dafür keine MAC-Adressen, Hostnamen oder Geräteinformationen an einen Logo- oder Herstellerdienst.

Die Zuordnung ist eine Vermutung. Beispielsweise weist `BRW123456ABCDEF` auf Brother hin, `drucker.fritz.box` dagegen enthält keinen Herstellerhinweis. Ein Router bekommt nur bei passendem Hinweis ein Herstellerkennzeichen. Widersprechen sich Angaben zu verschiedenen Marken, bleibt das neutrale Gerätesymbol. Bei CM-Geräten mit zusätzlicher Espressif-Modellangabe hat der Name des CM-Geräts Vorrang.

Über die Gerätedetails lässt sich ein Hersteller wählen und die automatische Zuordnung ändern oder abschalten. Der globale Schalter für die Herstelleranzeige blendet die Kennzeichen aus, ohne die Zuordnungen zu löschen. Die Symbole für Drucker, Router, Computer und weitere Gerätearten bleiben dabei erhalten.

## Herkunft der Grafiken

[brands.js](../app/src/main/assets/brands.js) enthält 35 Herstellerzuordnungen. Für 16 davon gibt es eingebettete Logo-Vektoren. Hinzu kommen das für CM IP-Scanner gezeichnete CM-Monogramm und 16 eigene, neutrale Gerätesymbole. Bei 18 Marken kombiniert die App ein Gerätesymbol mit einer kurzen Textangabe. Dazu gehören FRITZ!, Apple, HP, Raspberry Pi, Espressif und Synology. Diese Beschriftungen sind in der Standardschrift gesetzt.

Die externen Vektoren dienen ausschließlich der Wiedererkennung eines Geräts. Namen und Marken gehören ihren jeweiligen Inhabern. Aus der Anzeige ergibt sich keine Partnerschaft oder Empfehlung durch einen Hersteller.

### Simple Icons

Die folgenden 14 Pfade stammen aus [Simple Icons 16.40.0](https://www.npmjs.com/package/simple-icons/v/16.40.0). Die erste Spalte führt zum verwendeten Pfad. Die zweite Spalte verweist auf die im Paket hinterlegte Herkunft. Sony erscheint zur Lesbarkeit auf Weiß in Schwarz. Siehe auch [Lizenz des Projekts](https://github.com/simple-icons/simple-icons/blob/16.40.0/LICENSE.md) und [Hinweise zu Marken und den Rechten an einzelnen Zeichen](https://github.com/simple-icons/simple-icons/blob/16.40.0/DISCLAIMER.md).

| Pfad | Herkunft |
| --- | --- |
| [Acer](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/acer.svg) | [Quelle](https://www.acer.com) |
| [ASUS](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/asus.svg) | [Quelle](https://www.asus.com) |
| [Bosch](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/bosch.svg) | [Quelle](https://www.bosch.de) |
| [Epson](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/epson.svg) | [Quelle](https://global.epson.com/IR/library/) |
| [Lenovo](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/lenovo.svg) | [Quelle](https://news.lenovo.com/press-kits/) |
| [MikroTik](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/mikrotik.svg) | [Quelle](https://mikrotik.com/aboutus) |
| [QNAP](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/qnap.svg) | [Quelle](https://marketing.qnap.com/resource/qnap-logo-k100) |
| [Samsung](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/samsung.svg) | [Quelle](https://www.samsung.com/us/about-us/brand-identity/logo/) |
| [Shelly](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/shelly.svg) | [Quelle](https://shelly.com) |
| [Sonos](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/sonos.svg) | [Quelle](https://www.sonos.com/en-gb/home) |
| [Sony](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/sony.svg) | [Quelle](https://www.sony.com) |
| [TP-Link](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/tplink.svg) | [Quelle](https://www.tp-link.com) |
| [Ubiquiti](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/ubiquiti.svg) | [Quelle](https://www.ui.com) |
| [Xiaomi](https://github.com/simple-icons/simple-icons/blob/16.40.0/icons/xiaomi.svg) | [Quelle](https://www.mi.com/global) |

### Wikimedia Commons

- [Brother logo.svg](https://commons.wikimedia.org/wiki/File:Brother_logo.svg) von Brother Industries, Ltd.
- [Canon logo.svg](https://commons.wikimedia.org/wiki/File:Canon_logo.svg) von Canon Inc.

Die App nutzt jeweils die numerischen Formdaten und die Farbe der Vorlage. Weder externe Verweise noch fremde Skripte oder Stylesheets gelangen in die Oberfläche.

### Weiterführende Markenhinweise

- [FRITZ! und Anwendungen von Dritten](https://fritz.com/pages/schnittstellen)
- [Apple](https://www.apple.com/legal/intellectual-property/guidelinesfor3rdparties.html)
- [HP](https://www.hp.com/us-en/terms-of-use.html)
- [Raspberry Pi](https://www.raspberrypi.com/trademark-rules/)
- [Espressif](https://www.espressif.com/en/about-espressif/logo-guidelines)
- [Synology](https://design.synology.com/elements/logo)

## Prüfung

`python3 tests/brands_test.py` prüft die Zuordnung, widersprüchliche Hinweise, manuelle Auswahl, den globalen Schalter, die SVG-Pfade und das Ausbleiben externer Anfragen im isolierten Test. Dafür werden Playwright und Chromium benötigt. Über `CHROMIUM_BIN` lässt sich ein eigener Browserpfad festlegen.
