<div align="center">

<img src="docs/logo.png" width="110" alt="Raphtor Mobile Browser">

# Raphtor Mobile Browser

**The browser for your Android phone. Dark, fast and with password sync to your PC.**

[![Download](https://img.shields.io/badge/Download-Android_APK-7c5cff?style=for-the-badge&logo=android&logoColor=white)](https://github.com/RapHuhn2000/raphtor-handybrowser/releases/latest/download/Raphtor-Handybrowser.apk)
[![Website](https://img.shields.io/badge/Website-visit-2b2b36?style=for-the-badge)](https://raphuhn2000.github.io/raphtor-handybrowser/en/)
[![License](https://img.shields.io/badge/License-MIT-2b2b36?style=for-the-badge)](LICENSE)

[Deutsch](README.md) · English

<img src="docs/startseite.png" alt="The Raphtor start page on a phone" width="300">

</div>

## Why Raphtor?

The counterpart to the Windows browser [Raphtor](https://github.com/RapHuhn2000/raphtor): same style, same ideas, made for your phone. Only 4.5 MB. The interface is currently in German.

| | |
|---|---|
| 🌙 **Always dark** | Every page is darkened. Start page with clock, Google search and tiles (long press to edit). |
| 🛡️ **Ads gone** | DNS ad blocker (AdGuard) and phishing warning. |
| 🔑 **Password manager** | Encrypted vault with fingerprint and autofill. Same format as on the PC (`vault.bin` can be imported). |
| 🔄 **Sync with your PC** | Sync passwords over Wi-Fi with Raphtor on your PC. Pair once, then it runs automatically. |
| 🗂️ **Tabs with previews** | List, cards or grid, plus a private tab. |
| 🔎 **Handy on the go** | Find in page, translate, pull to refresh, swipe from the edge for back and forward. |
| 🔗 **Links** | Links from other apps open in Raphtor, a long press on links shows a menu to share or open. |
| ⚙️ **Control** | Permissions per site, profiles, download guard, bookmarks and history with search. |
| 🎨 **Designs** | Seven designs to choose from (Settings → Appearance), plus a little raptor and soft background animations, all can be switched off. |
| 🐍 **Offline game** | No connection? Raptor Snake is waiting: tap to start, swipe to steer. |

## Install

1. [**Download Raphtor-Handybrowser.apk**](https://github.com/RapHuhn2000/raphtor-handybrowser/releases/latest/download/Raphtor-Handybrowser.apk) (all versions under [Releases](https://github.com/RapHuhn2000/raphtor-handybrowser/releases)).
2. Tap the file. If Android asks, allow "Install from unknown sources".
3. Done. The app checks for updates on start (at most every 12 hours) and under Menu → Settings. Android asks for your confirmation before installing.

Requires Android 8.0 or newer.

## Feedback

Found a bug or have an idea? [Report a bug](https://github.com/RapHuhn2000/raphtor-handybrowser/issues/new?template=bug.yml) · [Suggest an idea](https://github.com/RapHuhn2000/raphtor-handybrowser/issues/new?template=idea.yml)

## Build it yourself

Requires JDK 17 and the Android SDK (platform 34, build tools 34.0.0).

```
./gradlew assembleDebug
```

## License

MIT, Copyright (c) 2026 RapHuhn2000. See [LICENSE](LICENSE).
