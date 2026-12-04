# Little Learners 🦉

A voice-first, cartoon-style educational app for children aged 3–6 that teaches **English and
Urdu** through pictures, sounds, speaking, repetition and positive feedback. It runs **entirely
on the device**: no backend, no accounts, no cloud AI, no analytics, no ads – and **no INTERNET
permission**.

## Features

* **21 learning categories** in 5 groups (Foundations, Objects & World, Language, Listen & Speak,
  Life Skills), all driven by one reusable learning engine and a bundled content file.
* **9 activity types**: identify the picture, speak the answer, listen & repeat, count objects,
  identify the sound, complete the word, pronounce the letter (English/Urdu alphabets: hear the
  letter and tap the matching glyph from a few choices — no character shown up front and no
  speaking required, since letter names are easy to mishear/mispronounce for young children),
  recite a rhyme line, speak a sentence.
* Sessions of **5 / 10 / 20** questions, three difficulty levels, number ranges **1–10, 1–20,
  1–50, 1–100 or custom**, practice / **revision of missed items** / random "Surprise mix".
* **Offline speech recognition** (English, bundled Vosk model) with a provider abstraction;
  Urdu voice is used only where the device has a verified on-device Urdu model, otherwise
  activities automatically become listen-and-tap (see `docs/SPEECH_FEASIBILITY.md`).
* Three evaluation outcomes – **CORRECT / RETRY / UNCLEAR** – with Urdu-aware normalisation, number
  words (EN + UR, 0–100), alternative answers, confidence thresholds; unclear audio never counts
  against the child.
* Gamification without competition: stars, stickers, badges, category trophies, star milestones,
  streaks, mascot reactions and confetti.
* **Parent area** behind a parental gate: multiple child profiles, summary stats, accuracy per
  category and language, frequently missed items, history with every attempt, category progress,
  daily time limit, audio/voice settings, language, speech status per language, local JSON export,
  per-child reset/delete and delete-everything.
* Full **Urdu UI** (RTL layout, Noto Nastaliq Urdu font) switchable in-app without internet.

## Building

Requirements: Android Studio (2026.x) with the bundled JBR, Android SDK 37.

```bash
./gradlew :app:assembleDebug           # build the APK
./gradlew :app:testDebugUnitTest       # 90 JVM tests (engine, Room via Robolectric, migration, ViewModel)
./gradlew :app:connectedDebugAndroidTest   # on-device tests (offline compliance, Vosk, migration, Compose UI, E2E)
```

If your shell's `JAVA_HOME` points to a missing JDK, use Android Studio's runtime, e.g.
`JAVA_HOME=<Android Studio>/jbr`.

### Bundled speech model

`app/src/main/assets/vosk/en-us/` contains `vosk-model-small-en-us-0.15` (Apache-2.0, ~68 MB
unpacked). It is fetched once at development time:

```powershell
curl.exe -L -o vosk.zip https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip
Expand-Archive vosk.zip tmp; Copy-Item -Recurse tmp/vosk-model-small-en-us-0.15/* app/src/main/assets/vosk/en-us/
```

The app itself never downloads anything. If the folder is missing the app still builds and runs;
English voice activities then fall back to the Android on-device recognizer (if installed) or to
listen-and-tap.

## Architecture

Single Gradle module, organised by layer and feature (MVVM + clean architecture, Hilt DI):

```
app/src/main/java/com/bsg/littlelearners/
  core/
    common/        coroutine dispatchers & app scope (Hilt)
    designsystem/  theme (Fredoka + Noto Nastaliq), LocalizedApp (in-app locale + RTL), owl mascot, components, parental gate
    navigation/    Navigation 3 routes + AppNavHost
    database/      Room AppDatabase (v3), entities, DAOs, versioned migrations
    audio/         offline-only TTS, synthesised sound effects, bundled-audio playback (AudioPlayer)
    speech/        SpeechRecognitionProvider, Vosk + Android on-device providers, MicrophoneRecorder
    permissions/   microphone permission policy + Compose handler
  data/
    content/       ContentSeeder – loads assets/content/content.json into Room (versioned)
    repository/    Room/DataStore implementations + Hilt bindings
  domain/
    model/         Category, ContentItem, LearningQuestion, enums …
    engine/        the reusable learning engine (pure Kotlin, unit tested)
    repository/    repository interfaces
  feature/         onboarding, profiles, languages, home (+ all categories), categories (config),
                   learning (activity + listening + feedback), results, rewards, parent (dashboard,
                   progress, history, settings, privacy & data)
app/src/main/assets/content/content.json   all bundled learning content (21 categories, 300+ items)
```

### The learning engine (`domain/engine`)

| Module | Class |
|---|---|
| Category configuration | `Category` (from content) + `CategoryConfigViewModel` |
| Local content repository | `ContentRepository` / `ContentSeeder` |
| Question generator | `QuestionGenerator` |
| Question renderer | `LearningScreen` / `QuestionVisualView` |
| Audio playback | `AudioPlayer` (`AudioPlaybackManager`, `SpeechSynthesizer`, `SoundEffectPlayer`) |
| Microphone recording | `MicrophoneRecorder` |
| On-device speech recognition | `SpeechRecognitionManager` + providers |
| Normalisation & evaluation | `AnswerNormalizer`, `NumberWords`, `AnswerEvaluator`, `PronunciationScorer` |
| Feedback | `FeedbackProvider` |
| Session manager | `SessionEngine` |
| Rewards | `RewardsCalculator`, `AchievementCatalog`, `AchievementEvaluator` |
| Progress tracking | `ProgressRepository` |

Adding a category or items requires **no code**: edit `content.json` and increase its `version`.

### Data

Room v3 (schemas exported to `app/schemas`, migration 2→3 tested on JVM and device). Content
tables are re-seeded from the asset when its version increases; user tables (profiles, sessions,
questions log, attempts, progress, child achievements, parent settings) are never touched by
seeding. App preferences (UI language, onboarding state, active child) are in DataStore.

## Offline behaviour

* No INTERNET / ACCESS_NETWORK_STATE permission (explicitly removed from the merged manifest).
* All content, fonts, the speech model and illustrations (system emoji, Unicode ≤ 9) are local;
  sound effects are synthesised at runtime.
* TTS uses only voices with `isNetworkConnectionRequired == false`.
* Speech recognition uses only in-process Vosk or `createOnDeviceSpeechRecognizer`.
* Cloud backup and device-transfer are disabled; parents can export a JSON file locally.

## Supported devices

Android 7.0 (API 24) and newer, phones and tablets. Voice input needs a microphone; the English
model needs ~300 MB free RAM while listening. On API < 33 Urdu voice input is never enabled
(language support cannot be verified there).

## Known limitations

* **Urdu speech recognition** is not bundled – no suitable offline Urdu model with a compatible
  licence was found for this release. Urdu voice works only on devices whose on-device recognizer
  reports an installed Urdu model; otherwise Urdu activities are listen-and-tap.
* Recognition accuracy for young children's voices has **not yet been measured**; the evaluator is
  deliberately lenient and never penalises unclear audio.
* No phoneme-level pronunciation scoring (interface present, implementation intentionally absent).
* Read-aloud prompts depend on the device having an offline TTS voice for the language (most
  devices have English; Urdu voices are less common). Without one, prompts are shown as text and
  hear-and-find activities become picture activities. No prerecorded audio is bundled yet; the
  engine already plays `assets/audio/...` files referenced by content items.
* Illustrations are system emoji plus an original vector owl; dedicated illustrations can be
  referenced from content later.
* The bundled English model adds ~40 MB to the APK.

See `docs/DEVELOPMENT_PROGRESS.md` for status and `docs/SPEECH_FEASIBILITY.md` for the speech
research.
