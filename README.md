# Hánzhì (涵帙)

An offline-first Android Chinese graded reader, web novel browser, and FSRS spaced-repetition flashcard app built with Kotlin and Jetpack Compose.

[![Download Latest APK](https://img.shields.io/badge/Download-Android%20APK-C84B31?style=for-the-badge&logo=android&logoColor=white)](../../releases/latest)
[![Latest CI Build](https://img.shields.io/badge/CI%20Build-Latest%20APK-223146?style=for-the-badge&logo=githubactions&logoColor=white)](../../actions/workflows/build-apk.yml)

> **Download for Android:** Grab the latest APK from [**Releases**](../../releases/latest), or download the newest automated APK artifact from [**GitHub Actions**](../../actions/workflows/build-apk.yml) (click the latest green run → **Artifacts**).

## Features

- **Graded Reading Library**
  - Includes 15 built-in graded stories spanning **HSK 1–6** with custom woodblock-inspired cover art, reading-time estimates, and per-chapter progress tracking.
  - Paste any Chinese text or import articles directly from URLs.
- **Built-in Web Novel Browser & Chapter Reader**
  - Browse Chinese web novel sites (e.g., Qidian and other mobile novel sites) inside the embedded browser and switch seamlessly into clean Reader Mode.
  - Automatically groups downloaded chapters into books, supports batch chapter downloads ahead, and keeps reading position synced across chapters.
- **Instant Tap-to-Define Dictionary & Contextual Pinyin**
  - Bundled offline **121,890-entry** unified **CC-CEDICT + HSK 3.0 (Levels 1–6 & Band 7–9) + SUBTLEX-CH** frequency dictionary.
  - Powered by **HanLP Portable 1.8.5** for Chinese word segmentation, named-entity recognition (Chinese, foreign, and Japanese character names), and context-aware polyphone (`多音字`) disambiguation via PKU POS tagging and `PinyinDictionary`.
  - Customizable Pinyin overlays (`All` / `Off`), tone-colored Pinyin with custom color pickers, HSK/frequency underlines, font size, line height, word spacing, and light/dark/jade/OLED reader themes.
  - Double-tap any sentence or clause for a floating translation popover with clause stepping, external references (Pleco, Google Translate, DeepL, MDBG), audio playback, and copy.
- **FSRS Flashcards & Wordbook**
  - Anki-style recognition flashcards scheduled with **FSRS** (Free Spaced Repetition Scheduler) and 20-minute learn-ahead rotation.
  - One-tap installation of **HSK 3.0** decks with curated Tatoeba example sentences, front-card Pinyin & Example hints, configurable audio auto-play (`Never`, `Before reveal`, `After reveal`), undo history, bury/suspend/reset actions, and 30-day study statistics.
- **Offline Mandarin Text-to-Speech**
  - Sentence-by-sentence read-along audio in the Reader and word/example pronunciation in Dictionary & Flashcards using on-device Android Mandarin TTS voices with adjustable speed and pitch.
- **Instant Startup Caching**
  - Synchronously restores cached settings, Library metadata, and Wordbook deck summaries on Frame 1 while Room reconciles in the background, paired with persisted binary chapter-segmentation caches.

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3
- **Architecture:** MVVM with `StateFlow`, manual `AppContainer` dependency graph, Navigation Compose
- **Persistence & Caching:** Room v1 (SQLite + KSP with indexed projections), synchronous reactive `SettingsStore`, startup snapshot cache, binary chapter segment cache (`HZSC`)
- **Chinese NLP & Data:** HanLP Portable 1.8.5, CC-CEDICT, HSK 3.0, SUBTLEX-CH, Tatoeba example sentences
- **Networking & Media:** OkHttp, Coil, Android `TextToSpeech`

## Project Structure

```text
app/src/main/
├── assets/
│   ├── cc_cedict.dat          # Gzipped unified CC-CEDICT + HSK 3.0 + SUBTLEX-CH store
│   └── tatoeba_zh.dat         # Gzipped curated Mandarin-English example sentences
└── java/com/hanzhi/
    ├── audio/                 # Android Mandarin TTS manager & offline voice filtering
    ├── data/
    │   ├── dictionary/        # CcCedictStore, HanLpEngine, ChineseSegmenter, SegmentCacheCodec
    │   ├── local/             # HanzhiDatabase (v1), DAOs, SettingsStore, StartupSnapshotCache, StarterLibrary
    │   ├── remote/            # Web article fetcher, series chapter downloader, sentence translator
    │   ├── repository/        # LibraryRepository, SeriesRepository, WordbookRepository, DailyStatsTracker
    │   └── srs/               # Pure FSRS-5 scheduler & Anki-style study queue builder
    ├── ui/
    │   ├── browser/           # WebView novel browser, HSK 1–6+ catalog & chapter extractor
    │   ├── components/        # Shared cards, tone-colored text, custom vector icons
    │   ├── dictionary/        # Offline dictionary search & detail sheets
    │   ├── library/           # Local & Online library, book groups, import flows
    │   ├── navigation/        # HanzhiApp pager tabs & Navigation Compose host
    │   ├── reader/            # Ruby text renderer, word & sentence popovers, audio bar
    │   ├── settings/          # Appearance, Pinyin colors, TTS, and study settings
    │   ├── theme/             # Material 3 color schemes & typography
    │   └── wordbook/          # Decks, FSRS flashcard review, card browser, stats
    └── util/                  # Pleco launcher and utility helpers
```

## Building & Testing

### Prerequisites

- Android Studio (or JDK 11+ with Android SDK configured via `ANDROID_SDK_ROOT`)

### Build Debug APK

```bash
./gradlew assembleDebug
```

### Run Unit Tests

```bash
./gradlew :app:testDebugUnitTest
```

## Data & Open-Source Attributions

- **CC-CEDICT** — Community-maintained Chinese-English dictionary ([CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)).
- **HanLP Portable** — Natural Language Processing toolkit by hankcs ([Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0)).
- **Tatoeba** — Crowdsourced example sentences ([CC BY 2.0 FR](https://creativecommons.org/licenses/by/2.0/fr/)).
- **SUBTLEX-CH** — Mandarin word frequency norms.
- **FSRS** — Free Spaced Repetition Scheduler algorithm.
