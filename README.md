<p align="center">
  <img src="docs/feature-graphic-1825.png" alt="Shinjikai — Japanese ⇄ Arabic offline dictionary for Android" width="720" />
</p>

<h1 align="center">Shinjikai · 深辞海</h1>

<p align="center"><b>English</b> · <a href="./README.ar.md">العربية</a></p>

<p align="center">An offline Japanese ⇄ Arabic dictionary for Android, built with Kotlin and Jetpack Compose.</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.shinjikai.dictionary"><img src="https://img.shields.io/badge/Google%20Play-Get%20it-800000?logo=googleplay&logoColor=white&style=for-the-badge" alt="Get it on Google Play" height="36" /></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-7.0%2B-800000?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.2-800000?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.2" />
  <img src="https://img.shields.io/badge/License-MIT-800000?style=flat-square" alt="MIT License" />
</p>

---

## Features

- **Search in any script.** Type Japanese (kanji or kana), Arabic, or romaji. Conjugated verbs and adjectives are reduced to their dictionary form.
- **80,000+ entries, fully offline.** The app ships with a compressed SQLite full-text search index. Searches and word pages work without a connection.
- **Rich word pages.** Each page shows furigana, JLPT level, a commonness level, categories, Arabic meanings, Japanese definitions, related words, and audio pronunciation.
- **Browse the dictionary** by category, or shuffle through random entries.
- **Bookmarks and history.** Save words, revisit past searches, and export your bookmarks to CSV.
- **Anki export.** Send any word straight to AnkiDroid as a flashcard.
- **Yomitan import.** Add your own Yomitan dictionary archives alongside the built-in data.
- **Material 3 UI** with an Arabic-first RTL layout, light and dark themes, and dynamic color.

## Build

Use Android Studio with Android SDK 36. The Gradle daemon uses JDK 21 and the app targets JVM 17.

```bash
git clone https://github.com/objx0/Shinjikai-Android.git
```

1. Open the project in Android Studio and let Gradle sync.
2. Run the `app` configuration on a device or emulator (Android 7.0 / API 24 or newer).

Firebase (Analytics and Crashlytics) is optional. It is only enabled when `app/google-services.json` is present, and builds work fine without it.

## Bundled dictionary

To refresh the bundled [`1Selxo/Shinjikai`](https://github.com/1Selxo/Shinjikai) dataset, run the fetch script in PowerShell.

```powershell
.\scripts\fetch-bundled-dictionary.ps1
```

The script downloads the dataset into `app/src/main/assets/bundled_dictionary/`. It compresses the `data_*.jsonl` files to `.jsonl.xz` and packs the images into git-safe, chunked `tar.xz` archives.

Gradle runs `:dictionary-builder:buildDictionary` when building the APK. It uses the same mapping as the Android importer and generates a gzip-compressed Room database with its FTS index, plus small XZ files for word pages. Repeated word references, example sentences and kanji are stored once. The first build can take several minutes. Gradle reuses the results until the inputs change or the build is cleaned. Keep `dictionary-builder/src/main/resources/schema.sql` in sync with the Room schema and version.

The task `:dictionary-builder:buildPictures` unpacks the split image archive at build time. It keeps one copy of each distinct file and maps the original names to these assets. The APK contains the original image bytes and omits the source archives.

On first launch Room unpacks the search database in the background. The app reads images directly from the APK and loads examples and related words on demand. Existing local images take priority. Upgrades keep these files, imported dictionaries and bookmarks. A changed bundle replaces only the bundled entries.

To check a debug APK against all source IDs, the full-text index, word pages, original pictures and the update manifest, run the following commands from the repository root. The optional verification script requires Python 3.9 or newer with SQLite FTS4 support.

```bash
bash gradlew :app:testDebugUnitTest :app:assembleDebug
python3 scripts/verify-bundled-index.py
```

For additional Android 15 tests without a device, run `bash gradlew -PandroidHostTests=true :app:testDebugUnitTest`. These Robolectric tests use the generated assets, open and repair the Room database, check local image overrides and exercise Arabic layouts at 200% text size in portrait and landscape. The first run downloads the Android test runtime.

With a connected Android test device, run `bash gradlew :app:generateBaselineProfile` to record startup, tab navigation, searching for 猫, opening the result and scrolling through its meanings.

## Project structure

| Path | Contents |
| --- | --- |
| `app/src/main/java/com/shinjikai/dictionary/` | Compose UI, navigation, and screens |
| `…/data/` | Models, Room database, repositories, importers, and search |
| `…/integration/` | Anki and CSV exporters |
| `app/src/main/res/` | Strings, icons, and fonts |
| `dictionary-builder/` | JVM tasks for the offline index, compressed pages and images |
| `scripts/` | Bundled-dictionary tooling |

## Tech stack

Kotlin · Jetpack Compose (Material 3) · Room with FTS · Paging 3 · DataStore · Coroutines · Coil · Baseline Profiles

## Credits

- Dictionary data: [Shinjikai](http://shinjikai.app)
- Bundled dataset: [1Selxo/Shinjikai](https://github.com/1Selxo/Shinjikai)
- Japanese deinflection rules: [Yomitan](https://github.com/yomidevs/yomitan/tree/master/ext/js/language/ja) (GPL-3.0-or-later)

> **Unofficial app.** The dictionary content comes from [shinjikai.app](http://shinjikai.app) and belongs to its authors. This app is an independent project and is not affiliated with or endorsed by them.

## License

The app's source code is released under the [MIT License](./LICENSE). The dictionary data is not covered by this license and stays subject to the terms set by its original source.
