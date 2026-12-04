# Development progress

_Last updated: 2026-12-04_

## Status by phase

| Phase | Item | Status |
|---|---|---|
| 1 | Environment inspected (AGP 9.5.3, Kotlin 2.2.10, compileSdk/targetSdk 37, minSdk 24) | ✅ |
| 1 | Gradle cleaned: removed Retrofit, OkHttp, Moshi, Play Services Location, CameraX, Coil, Accompanist; added Hilt, Room plugin, kotlinx-serialization-json, Vosk + JNA, Robolectric, room-testing | ✅ |
| 1 | INTERNET permission removed (verified in merged manifest), RECORD_AUDIO added, cloud backup disabled | ✅ |
| 1 | Design system: palette, Fredoka + Noto Nastaliq typography, in-app locale/RTL, drawn owl mascot, components | ✅ |
| 1 | Navigation 3 graph with Hilt view models (assisted injection for category/session args) | ✅ |
| 1 | Room v3 + exported schemas + tested 2→3 migration; content seeded from `content.json` | ✅ |
| 2 | Reusable engine: generator, evaluator, normaliser, number words, session engine, rewards, feedback | ✅ unit tested |
| 2 | Audio: offline-only TTS, synthesised effects, bundled-asset playback | ✅ (device listening test pending) |
| 2 | Microphone recorder (in-memory only) + permission policy | ✅ unit tested |
| 2 | Speech provider abstraction: Vosk (bundled EN) + Android on-device (verified languages only) | ✅ code + JVM tests; ⚠️ device run pending |
| 3 | 21 categories, 306 items, EN + UR, 9 activity types, category-specific accepted answers | ✅ validated by tests over the real content file |
| 4 | Stars, stickers (21), badges (10), trophies (21), milestones (6), streaks, confetti | ✅ |
| 4 | Parent dashboard, category progress, history with attempt detail, settings, privacy & data, profile management | ✅ |
| 5 | 90 JVM tests passing | ✅ |
| 5 | Instrumented tests written and compiling (offline compliance, Vosk on device, MigrationTestHelper, Compose UI, E2E flow) | ✅ compile / ⚠️ not yet run |
| 5 | Run on a physical device + airplane-mode check | ⚠️ blocked: device refused USB install (see below) |
| 5 | Release build (R8) size check | ⏳ next |

## Test inventory

JVM (`./gradlew :app:testDebugUnitTest`) – 90 tests, 0 failures:

* `AnswerNormalizerTest` (12) – case/punctuation, EN/UR number words 0–100 round-trip, Urdu letter unification, diacritics, Urdu punctuation
* `AnswerEvaluatorTest` (22) – English & Urdu CORRECT/RETRY/UNCLEAR, confidence thresholds, constrained-grammar guard, sentences by difficulty, taps
* `QuestionGeneratorTest` (18) – sizes 5/10/20, no repetition, distinct options, no answer leaks, voice→tap fallback, revision, number presets + custom range, counting, random mix, **all 21 bundled categories × languages × voice on/off**
* `SessionEngineTest` (8), `RewardsTest` (9) – attempts, unclear never costs attempts, stars, achievements
* `MicPermissionPolicyTest` (4), `SpeechRecognitionManagerTest` (2), `VoskParsingTest` (3)
* `DatabaseTest` (6, Robolectric + real SQLite) – seeding, cascade delete, progress aggregation, revision keys, dashboard stats
* `MigrationTest` (1, Robolectric) – v2 DB built from `2.json`, migrated, validated by Room
* `LearningViewModelTest` (5, Robolectric) – full voice session to results, unclear retry, tap fallback, mic denied, empty state

Instrumented (`./gradlew :app:connectedDebugAndroidTest`):

* `OfflineComplianceTest`, `VoskOnDeviceTest`, `MigrationInstrumentedTest`, `ComposeUiTest` (8), `AppFlowTest` (E2E)

## Device verification plan (to run on a physical phone)

1. Enable *Developer options → Install via USB* (Xiaomi/MIUI/HyperOS also requires confirming the
   install prompt on the phone), then run `connectedDebugAndroidTest`.
2. Enable **airplane mode**, launch the app, complete onboarding, play a session in several
   categories in English and Urdu, check rewards, parent dashboard, export and delete.
3. Voice: say correct, wrong and no answers in English; confirm CORRECT / RETRY / UNCLEAR and that
   Cancel stops the microphone immediately (mic indicator disappears).
4. Check Parent Settings → *Offline speech on this device* reports the truthful status for Urdu.
5. Note recognition errors with a child speaker (with parental consent; no recordings kept).

## Next steps

* Run the device plan above; tune `UNCLEAR_CONFIDENCE_THRESHOLD` / `CONSTRAINED_MATCH_MIN_CONFIDENCE` from real child data.
* Release build with R8 and measure APK size; consider an install-time asset pack for the Vosk model.
* Commission/record original audio for rhymes and Urdu prompts (engine already supports `assets/audio`).
* Evaluate a Whisper-based or Hindi-model provider for Urdu behind the same interface.
