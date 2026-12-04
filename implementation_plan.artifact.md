# Little Learners - Implementation Plan

Little Learners is an interactive, multilingual educational Android application built with Jetpack Compose, Material 3, and Room. Designed for children, it offers engaging learning sessions across numbers, colors, shapes, and animals, featuring robust speech evaluation (supporting English and Urdu), progress tracking, rewards, and parental controls.

## User Review Required

> [!IMPORTANT]
> The app implements a full offline-first Room database architecture with reactive Flows, Jetpack Navigation 3 state-driven navigation, and a comprehensive voice/text evaluation engine supporting English and Urdu normalization.

## Proposed Changes

### Data Layer & Persistence
- **AppDatabase & DAOs**: Room entities and DAOs for profiles, categories, content, sessions, attempts, progress, and settings.
- **LocalContentRepository**: Abstracted data access repository handling synchronization and CRUD operations.

### Learning & Evaluation Engine
- **AnswerEvaluationEngine**: Advanced evaluation with normalization (punctuation, Urdu diacritics/harakat, character mappings `ي` -> `ی`, `ك` -> `ک`), number word parsing, and Levenshtein distance fuzzy matching (`<= 2` edits).
- **RandomQuestionGenerator & SessionManager**: Dynamic question generation and interactive session tracking.

### UI & Navigation
- **Jetpack Compose M3**: Expressive components (`OwlMascot`, `ConfettiView`, `ParentalGateDialog`), Dynamic Color themes, and Navigation 3 type-safe routing.
- **Screens**: Splash, Profile Management, Home, Category Listing, Learning, Session Summary, Rewards, Parent Dashboard, and Settings.

## Verification Plan

### Automated Tests
- Unit tests (`AnswerEvaluationEngineTest`, `LearningContentAndGeneratorTest`, `LocalContentRepositoryTest`) via `./gradlew testDebugUnitTest`.
- Instrumented tests via `./gradlew connectedDebugAndroidTest`.

### Build Verification
- Clean build and APK packaging via `./gradlew assembleDebug`.
