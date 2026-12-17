<div align="center">

<img src="docs/logo.png" width="110" alt="Raphtor Handybrowser">

# Raphtor Handybrowser

**Der Browser für dein Android-Handy. Dunkel, schnell und mit Passwort-Abgleich zum PC.**

[![Download](https://img.shields.io/badge/Download-Android_APK-7c5cff?style=for-the-badge&logo=android&logoColor=white)](https://github.com/RapHuhn2000/raphtor-handybrowser/releases/latest/download/Raphtor-Handybrowser.apk)
[![Webseite](https://img.shields.io/badge/Webseite-ansehen-2b2b36?style=for-the-badge)](https://raphuhn2000.github.io/raphtor-handybrowser/)
[![Version](https://img.shields.io/github/v/release/RapHuhn2000/raphtor-handybrowser?style=for-the-badge&color=5b6cff&label=Version)](https://github.com/RapHuhn2000/raphtor-handybrowser/releases/latest)
[![Lizenz](https://img.shields.io/badge/Lizenz-MIT-2b2b36?style=for-the-badge)](LICENSE)

Deutsch · [English](README.en.md)

<img src="docs/startseite.png" alt="Die Startseite von Raphtor auf dem Handy" width="300">

</div>

## Warum Raphtor?

Das Gegenstück zum Windows-Browser [Raphtor](https://github.com/RapHuhn2000/raphtor): gleicher Stil, gleiche Ideen, passend für das Handy. Nur 4,5 MB groß.

| | |
|---|---|
| 🌙 **Immer dunkel** | Jede Seite wird abgedunkelt. Startseite mit Uhr, Google-Suche und Kacheln (lange drücken zum Bearbeiten). |
| 🛡️ **Werbung raus** | Werbeblocker per DNS (AdGuard) und Phishing-Warnung. |
| 🔑 **Passwortmanager** | Verschlüsselter Tresor mit Fingerabdruck und Autofill. Gleiches Format wie am PC (die Datei `vault.bin` lässt sich importieren). |
| 🔄 **Abgleich mit dem PC** | Passwörter per WLAN mit Raphtor am PC abgleichen. Einmal koppeln, danach automatisch. |
| 🗂️ **Tabs mit Vorschau** | Liste, Karten oder Raster, dazu ein privater Tab. |
| 🔎 **Praktisch unterwegs** | Suchen auf der Seite, Übersetzen, Ziehen zum Aktualisieren, Wischen vom Rand für zurück und vor. |
| 🔗 **Links** | Links aus anderen Apps öffnen in Raphtor, langes Drücken auf Links zeigt ein Menü zum Teilen und Öffnen. |
| ⚙️ **Kontrolle** | Berechtigungen pro Seite, Profile, Download-Wächter, Lesezeichen und Verlauf mit Suche. |
| 🎨 **Designs** | Sieben Designs zur Auswahl (Einstellungen → Aussehen), dazu ein kleiner Raptor und weiche Hintergrund-Animationen, alles abschaltbar. |
| 🐍 **Offline-Spiel** | Ohne Internet wartet Raptor-Snake: Tippen zum Start, Wischen zum Steuern. |

## Installieren

1. [**Raphtor-Handybrowser.apk herunterladen**](https://github.com/RapHuhn2000/raphtor-handybrowser/releases/latest/download/Raphtor-Handybrowser.apk) (alle Versionen unter [Releases](https://github.com/RapHuhn2000/raphtor-handybrowser/releases)).
2. Datei antippen. Wenn Android fragt, „Installation aus unbekannten Quellen“ erlauben.
3. Fertig. Die App prüft beim Start (höchstens alle 12 Stunden) und unter Menü → Einstellungen → „Nach Updates suchen“, ob es eine neuere Version gibt. Installiert wird erst nach deiner Bestätigung durch Android.

Voraussetzung: Android 8.0 oder neuer.

## Feedback

Fehler gefunden oder eine Idee? [Fehler melden](https://github.com/RapHuhn2000/raphtor-handybrowser/issues/new?template=fehler.yml) · [Idee vorschlagen](https://github.com/RapHuhn2000/raphtor-handybrowser/issues/new?template=idee.yml)

## Selbst bauen
Benoetigt JDK 17 und das Android-SDK (Plattform 34, Build-Tools 34.0.0).
```
./gradlew assembleDebug
```
Die APK liegt danach in `app/build/outputs/apk/debug/`. Fuer Updates, die sich ueber eine
bestehende Installation legen lassen, muss immer mit demselben Schluessel signiert werden
(Pfad zu einer `signing.properties` mit `storeFile`, `storePassword`, `keyAlias`, `keyPassword`
in der Umgebungsvariable `RAPHTOR_SIGNING`).

## Neue Version veroeffentlichen
`versionCode` und `versionName` in `app/build.gradle` erhoehen, bauen, dann eine Release mit
dem Tag `v<versionName>` anlegen und die APK anhaengen.

## Lizenz
MIT, Copyright (c) 2026 RapHuhn2000. Siehe [LICENSE](LICENSE).
