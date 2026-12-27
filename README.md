![DraftNIGA — MLBB Draft Assistant](docs/banner.png)

# Draft Navigation Interface for Gaming Assistance (DraftNIGA)

**DraftNIGA** is an MLBB draft assistant app for Android. It helps you plan ranked 5v5 drafts with lane-aware hero suggestions, ban recommendations, matchup outlook and live win probability — all scored on your device.

[![Release](https://img.shields.io/github/v/release/arpan-khan/DraftNIGA?style=for-the-badge&logo=github&label=release)](https://github.com/arpan-khan/DraftNIGA/releases/latest)
[![License](https://img.shields.io/github/license/arpan-khan/DraftNIGA?style=for-the-badge)](LICENSE)
[![Changelog](https://img.shields.io/badge/Changelog-view-2ea44f?style=for-the-badge&logo=gitbook&logoColor=white)](CHANGELOG.md)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#)

## Features

- **Draft cockpit** — track ally picks, enemy picks and bans across all five lanes with undo/redo-style drafting.
- **Smart suggestions** — tier-list placement is primary; win rate, trend, counters, synergy, team composition and matchup risk refine the ranking.
- **Ban recommendations** — ranks bans by enemy pick probability, lane strength and counter threats.
- **Matchup outlook** — two-sided risk analysis, win probability with an uncertainty band, toss-up flags and top-3 probability.
- **Hero browser** — hero details with stats, tier placements across lanes, and counter/synergy edges.
- **Lane-split tier list** — browse tiers for EXP, Jungle, Mid, Gold and Roam.
- **Sharing** — share a draft as a clean text summary or a dark image with hero heads.
- **Floating overlay** — a draggable panel and bubble for manual drafting in-game, with slot-aware search.
- **On-device & auto-updating** — scoring runs locally, official hero data and images sync automatically, and the app can check GitHub releases for updates.
- **Themes & motion** — dark, light or system theme with reduced-motion support.

## Download

Get the latest signed APK from the [Releases page](https://github.com/arpan-khan/DraftNIGA/releases/latest).

## Build from source

Requires JDK 17, Android SDK 35 and Android 8.0+ (minSdk 26).

```bash
git clone https://github.com/arpan-khan/DraftNIGA.git
cd DraftNIGA
./gradlew assembleDebug
```

On Windows use `gradlew.bat assembleDebug`. Release builds are signed via environment-provided signing values; debug builds work without a keystore.

## Links

- [Changelog](CHANGELOG.md)
- [License](LICENSE)
- [Issues](https://github.com/arpan-khan/DraftNIGA/issues)
- [Releases](https://github.com/arpan-khan/DraftNIGA/releases)

## Disclaimer

DraftNIGA is an unofficial fan-made project and is not affiliated with, endorsed by or sponsored by Moonton. Mobile Legends: Bang Bang and its assets belong to Moonton. The floating overlay is manual only — it never reads your screen or injects input.

## AI assistance

DraftNIGA was built with the help of AI coding tools.  
Ideas, testing and final decisions were guided by its author.
