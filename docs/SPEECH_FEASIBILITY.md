# Offline speech recognition – feasibility assessment

Little Learners must recognise short spoken answers from children aged 3–6, in English and Urdu,
**entirely on the device** (no network, no cloud transcription, no audio upload). This document
records what was evaluated, what was chosen and the known limitations. It is deliberately
conservative: nothing is claimed to work unless it was verified.

## Requirements recap

| Requirement | Consequence |
|---|---|
| No INTERNET permission | Every engine must run in-process or in an on-device system service that guarantees local processing |
| Short answers (a word, a number, a letter name, a short sentence) | Constrained vocabularies / grammars are possible and greatly improve accuracy |
| Children's voices | Adult-trained acoustic models will mis-hear more often → never punish unclear audio |
| Android 7.0+ (minSdk 24), low-cost devices | Model size and RAM matter |

## Candidates evaluated

| Engine | English | Urdu | Size | Licence | Offline guarantee | Verdict |
|---|---|---|---|---|---|---|
| `SpeechRecognizer.createSpeechRecognizer` + `EXTRA_PREFER_OFFLINE` | yes | rarely | system | system | **No** – "prefer" is a hint; the default service may stream audio to the cloud | **Rejected** (this is what the previous code used) |
| `SpeechRecognizer.createOnDeviceSpeechRecognizer` (API 31+) | yes, where the language pack is installed | only if the device's recognition service ships an Urdu on-device model (uncommon) | system | system | **Yes** – on-device by API contract | **Used** as a provider, only on API 33+ where `checkRecognitionSupport()` lets us verify the language is *installed*. We never call `triggerModelDownload` (needs network). |
| **Vosk** `vosk-model-small-en-us-0.15` | yes | – | 40 MB zip / ~68 MB on disk, ~300 MB RAM while loaded (Vosk docs) | Apache-2.0 | Yes – runs in-process | **Bundled, primary English engine** |
| Vosk Urdu | – | **no model exists** (checked alphacephei.com/vosk/models) | – | – | – | Not available |
| Vosk `vosk-model-small-hi-0.22` (Hindi, Devanagari output) | – | spoken Hindi/Urdu share much everyday vocabulary, but the output is Devanagari and Persian/Arabic-origin Urdu words differ | 42 MB | Apache-2.0 | Yes | **Not adopted** – would need a Devanagari→Urdu mapping and child-voice validation; documented as a future experiment |
| Whisper tiny/base (whisper.cpp, ONNX/LiteRT ports) | yes | multilingual incl. Urdu | 75–150 MB + runtime | MIT | Yes | **Not adopted yet** – published Urdu error rates for tiny/base are high, latency on low-end phones is seconds per utterance, no grammar constraint. Candidate for a future provider. |

## Decision

1. A provider abstraction (`core/speech/SpeechRecognitionProvider`) with two verified-offline
   implementations, tried in order:
   1. `VoskSpeechProvider` – bundled English model, **runtime grammar** built from each question's
      accepted answers + the on-screen options + `[unk]`. Anything outside the grammar returns
      `[unk]`, which is evaluated as UNCLEAR rather than wrong.
   2. `AndroidOnDeviceSpeechProvider` – only when the OS confirms the language model is installed.
2. **Urdu voice input is not claimed.** If no provider is available for Urdu on a device (the
   common case), every voice activity is automatically converted to a *listen-and-select* /
   *tap* variant by the question generator. Parents see the real status per language in
   *Parent Settings → Offline speech on this device*.
3. Evaluation (`domain/engine/AnswerEvaluator`) separates **transcript matching** from
   **pronunciation scoring**. No offline phoneme scorer for children with a suitable licence
   was validated, so `PronunciationScorer.Unavailable` is used and no score is ever invented.

## Evaluation rules (children-safe)

* CORRECT – any n-best hypothesis matches an accepted answer exactly, inside a short carrier
  phrase ("it's a lion"), or (for sentences/rhymes) at word level above a difficulty threshold.
* RETRY – a *confident* transcript that doesn't match (NEAR_MISS when character similarity ≥ 0.6).
* UNCLEAR – silence, recognizer error, `[unk]`, or a non-match with confidence < 0.35. A grammar-
  constrained match with word confidence < 0.5 is also UNCLEAR (likely noise snapped to the grammar).
  UNCLEAR never consumes an attempt; after two in a row the child is offered tapping instead.

## Privacy

Audio is captured with `AudioRecord` into memory (100 ms frames), fed to the recognizer and
discarded. Nothing is written to disk. Recording only starts on an explicit tap and stops on
Done/Cancel/timeout (5 s of initial silence, 8 s maximum). Only the transcript text is stored
with an attempt so parents can see what was heard.

## Verification status

| Item | Status |
|---|---|
| Unit tests: normaliser, evaluator (EN + UR), grammar building, Vosk result parsing, provider selection | ✅ automated |
| ViewModel flow with a fake recognizer (correct / unclear / unavailable / permission denied) | ✅ automated (Robolectric) |
| Vosk model loads and recognises on a real device | ⚠️ **Not yet verified** – requires a physical device; see `docs/DEVELOPMENT_PROGRESS.md` test plan |
| Recognition quality for children's voices | ⚠️ **Not yet measured** – needs a small consented test set of child recordings evaluated on-device |
| Android on-device recognizer for Urdu | ⚠️ Device-dependent; reported truthfully in Parent Settings |

## Size impact

The bundled English model adds ≈ 36–40 MB to the APK (compressed) and ≈ 68 MB on first use
(unpacked to `noBackupFilesDir`). Options if this is too large: ship it as a Play *install-time*
asset pack (still offline after install) or restrict ABIs with `ndk.abiFilters`.
