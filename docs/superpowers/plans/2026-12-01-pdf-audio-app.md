# PDF to Audio App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Play Store Android app that reads PDFs (text and scanned) aloud in natural on-device voices, exports M4A audio, and produces Short/Medium/Detailed summaries on-device where possible and via a Firebase backend otherwise.

**Architecture:** One Android app module plus one on-demand asset pack (`voicepack`) holding the Kokoro model. Every piece of audio — book or summary — flows through one pipeline: text → sentences → chunks → WAV chunk files (WorkManager foreground job, resumable) → ExoPlayer playlist for listening, Media3 Transformer for M4A export. Cloud summaries go through Firebase callable functions guarded by App Check (Play Integrity) and anonymous auth; the Anthropic key lives only in Secret Manager.

**Tech Stack:** Kotlin, Jetpack Compose + Material 3, Room, DataStore, WorkManager, Media3 (ExoPlayer, MediaSession, Transformer), PdfBox-Android, ML Kit (Text Recognition v2, Language ID, GenAI Summarization), sherpa-onnx AAR (Kokoro int8 multi-lang v1.0), Play Asset Delivery, Play Billing. Backend: Firebase Functions (TypeScript, gen 2), Firestore, App Check, `@anthropic-ai/sdk`, `googleapis` (androidpublisher), vitest + Firebase emulators.

**Spec:** `docs/superpowers/specs/2026-12-01-pdf-audio-app-design.md`

## Global Constraints

- Languages: EN, ES, FR, HI, IT, JA, PT, ZH. Kokoro covers all **except JA** (JA → system TTS).
- minSdk 26; compileSdk/targetSdk 36. Kotlin only, no Java sources.
- No DI framework: one `AppContainer` built in `PdfAudioApp.onCreate()`.
- applicationId placeholder `app.pdfaudio` — Haris replaces before first Play upload.
- Anthropic key: Secret Manager secret `ANTHROPIC_API_KEY`, never in the app or repo.
- Cloud model: `claude-haiku-5-5`. Check `stop_reason == "refusal"` before reading content.
- Quotas per calendar month (UTC): Free 3 cloud summaries, Pro 100. On-device and cached summaries don't count. Quota is consumed only on success.
- Summary word targets: Short ~300, Medium ~750, Detailed ~2,000. Output is plain prose for listening: no markdown, no bullet symbols, no tables. Written in the document's language.
- On-device summary only if: language ∈ {EN, JA} AND length = SHORT AND 400 chars < text AND estimateTokens(text) < 4,000 AND feature status ≠ UNAVAILABLE.
- Cloud input: ≤ 400K estimated tokens → one request; 400K–1M → map-reduce in 300K chunks; > 1M → reject, ask for a page range.
- Audio: chunk WAVs are the cache; export is AAC in `.m4a`, speed and pitch baked in; playback applies speed/pitch live.
- Every cloud summary needs one-time consent (DataStore flag `cloudConsent`). Every summary screen has a Report action.
- Foreground service type: `mediaProcessing` on API 35+, `dataSync` below.

## Review Focus

1. **Very large PDF (1,000+ pages):** extraction and OCR must go page by page and never hold all pages or bitmaps in memory → Task 3 test `extracts1000PagesWithoutHoldingAll`.
2. **App killed or phone rebooted mid-generation:** finished chunks are kept, half-written chunks are never played, the job resumes → Task 9 tests `resumeSkipsCompletedChunks`, `partialTmpFileIgnored`.
3. **Unsupported or mixed language (e.g. German, or JA text):** falls back to system TTS with a message, never crashes Kokoro → Task 8 test `unsupportedLanguageRoutesToSystem`.
4. **File moved/deleted after import (persisted URI dead):** clear "file no longer available" state, no crash → Task 5 and Task 11 tests `missingUriMarksDocumentUnavailable`.
5. **Offline, quota exhausted, or refusal on cloud summary:** clear message, quota unchanged → Task 13 tests `refusalDoesNotConsumeQuota`, `quotaExhaustedReturnsResourceExhausted`; Task 15 test `offlineShowsNeedsInternet`.

## Repository layout

```
android/                         Gradle project (settings, version catalog, app, voicepack)
  app/src/main/java/app/pdfaudio/
    PdfAudioApp.kt AppContainer.kt
    pdf/      PdfTextExtractor.kt TextCleaner.kt PageRasterizer.kt DocumentReader.kt
    ocr/      OcrEngine.kt
    lang/     AppLanguage.kt LanguageDetector.kt SentenceSplitter.kt TokenEstimate.kt
    tts/      TtsEngine.kt SystemTtsEngine.kt KokoroEngine.kt KokoroVoices.kt VoicePackManager.kt EngineSelector.kt
    audio/    ChunkPlanner.kt GenerationWorker.kt WavWriter.kt Exporter.kt
    player/   PlaybackService.kt PlayerController.kt
    summary/  Summarizer.kt OnDeviceSummarizer.kt CloudSummarizer.kt SummaryRouter.kt
    billing/  BillingRepository.kt
    data/     AppDatabase.kt entities/ daos/ SettingsStore.kt DocumentRepository.kt
    ui/       library/ document/ player/ settings/ summary/ theme/
  app/src/test/...  (JVM + Robolectric)    app/src/androidTest/...  (device)
  voicepack/src/main/assets/kokoro/   (git-ignored model files, fetched by script)
backend/
  firebase.json firestore.rules
  functions/src/ index.ts summarize.ts prompt.ts tokens.ts quota.ts purchases.ts report.ts
  functions/test/*.test.ts
scripts/fetch-voicepack.sh
```

Device-only tests (`androidTest`) can't run in a container without an emulator. Each task marks them; run them on a real phone before the closed test.

---

## Milestone 1 — PDF to text

### Task 1: Project skeleton

**Files:** Create `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`, `PdfAudioApp.kt`, `AppContainer.kt`, `ui/MainActivity.kt`, `ui/theme/Theme.kt`, `.gitignore`; Test `app/src/test/.../SmokeTest.kt`

**Interfaces:**
- Produces: `class AppContainer(context: Context)` (later tasks add `val` properties to it); `PdfAudioApp.container: AppContainer`.

- [ ] **Step 1:** `git init` at repo root. `.gitignore` includes `android/voicepack/src/main/assets/kokoro/`, `backend/functions/node_modules/`, `**/google-services.json`, `local.properties`, `build/`.
- [ ] **Step 2:** Version catalog with latest stable versions of every library in Tech Stack (record exact versions; no `+`). Compose BOM, Kotlin 2.x with Compose compiler plugin, KSP for Room.
- [ ] **Step 3:** `SmokeTest.appContainerBuilds()` — Robolectric, `ApplicationProvider.getApplicationContext<PdfAudioApp>().container` is not null.
- [ ] **Step 4:** Run `cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL, 1 test passed.
- [ ] **Step 5:** Commit `chore: android project skeleton`.

### Task 2: Languages, sentence splitting, token estimate

**Files:** Create `lang/AppLanguage.kt`, `lang/SentenceSplitter.kt`, `lang/TokenEstimate.kt`; Test `lang/SentenceSplitterTest.kt`, `lang/TokenEstimateTest.kt`

**Interfaces:**
- Produces:
  - `enum class OcrScript { LATIN, DEVANAGARI, JAPANESE, CHINESE }`
  - `enum class AppLanguage(val tag: String, val kokoroLang: String?, val ocrScript: OcrScript)` with rows `EN("en","en",LATIN)`, `ES("es","es",LATIN)`, `FR("fr","fr",LATIN)`, `HI("hi","hi",DEVANAGARI)`, `IT("it","it",LATIN)`, `JA("ja",null,JAPANESE)`, `PT("pt","pt-br",LATIN)`, `ZH("zh","",CHINESE)` (`""` = use zh lexicon); `companion fun fromTag(tag: String): AppLanguage?` (matches on primary subtag, e.g. `pt-PT` → PT).
  - `object SentenceSplitter { fun split(text: String, lang: AppLanguage, maxChars: Int = 300): List<String> }`
  - `fun estimateTokens(text: String): Int` = `ceil(nonCjkChars / 4.0) + cjkChars` (CJK = Han, Hiragana, Katakana code points).

- [ ] **Step 1: Failing tests**
  - `splitsEnglishKeepsAbbreviation`: `"Dr. Smith arrived. He sat."` → 2 sentences, first starts `"Dr. Smith"`.
  - `splitsChinese`: `"你好。今天下雨。"` → 2.
  - `splitsHindiDanda`: `"यह एक है। यह दो है।"` → 2.
  - `longSentenceSplitAtCommaUnderMax`: one 700-char sentence with commas → every part ≤ 300 chars, joined text equals input modulo whitespace.
  - `noBlankSentences`: `"\n\n  A.  \n"` → `["A."]`.
  - `estimateTokens("abcd") == 1`, `estimateTokens("你好") == 2`, `fromTag("pt-PT") == PT`, `fromTag("de") == null`.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*lang*'` → FAIL (unresolved).
- [ ] **Step 3:** Implement. Splitter uses `java.text.BreakIterator.getSentenceInstance(Locale.forLanguageTag(lang.tag))`; over-long sentences split at the last `,;:、，` before `maxChars`, else last space, else hard cut.
- [ ] **Step 4:** Run again → PASS.
- [ ] **Step 5:** Commit `feat: languages, sentence splitter, token estimate`.

### Task 3: Text extraction and cleanup

**Files:** Create `pdf/PdfTextExtractor.kt`, `pdf/TextCleaner.kt`; Test `pdf/TextCleanerTest.kt`, `pdf/PdfTextExtractorTest.kt` (Robolectric), `androidTest/.../LargePdfTest.kt`

**Interfaces:**
- Produces:
  - `data class PageText(val index: Int, val text: String)`
  - `class PdfTextExtractor(context: Context) { fun pageCount(uri: Uri, password: String? = null): Int; fun pages(uri: Uri, range: IntRange, password: String? = null): Sequence<PageText> }` — throws `PdfPasswordRequired` (wrong/missing password) and `PdfUnreadable`. `Sequence` is lazy: one page in memory at a time.
  - `object TextCleaner { fun clean(pages: List<PageText>, stripHeaders: Boolean): List<PageText> }`

- [ ] **Step 1: Failing tests** (fixtures created in test setup with PdfBox-Android `PDDocument`; no binary fixtures):
  - `TextCleanerTest.removesRepeatedHeaderFooter`: 6 pages each with first line `"ACME Annual Report"` and last line = page number → both removed when `stripHeaders = true`, kept when false. A line counts as header/footer if it's in the first/last 2 lines of ≥ 50% of pages after replacing digits with `#`.
  - `joinsHyphenatedLineBreak`: `"infor-\nmation"` → `"information"`.
  - `PdfTextExtractorTest.readsTextPages`, `emptyTextForImageOnlyPage` (page with only a drawn image → `text.isBlank()`), `encryptedNeedsPassword` (throws `PdfPasswordRequired` with no password; reads with `"test"`).
  - `LargePdfTest.extracts1000PagesWithoutHoldingAll` (device): 1,000-page generated PDF, iterate `pages()`, assert count 1,000 and `Runtime.totalMemory()-freeMemory()` stays < 150 MB.
- [ ] **Step 2:** Run unit tests → FAIL.
- [ ] **Step 3:** Implement with `PDFBoxResourceLoader.init(context)` once; `PDFTextStripper` with `startPage = endPage = i`, one page per iteration.
- [ ] **Step 4:** Run unit tests → PASS. Device test: `./gradlew :app:connectedDebugAndroidTest --tests '*LargePdfTest*'` on a phone.
- [ ] **Step 5:** Commit `feat: pdf text extraction and cleanup`.

### Task 4: OCR, language detection, DocumentReader

**Files:** Create `pdf/PageRasterizer.kt`, `ocr/OcrEngine.kt`, `lang/LanguageDetector.kt`, `pdf/DocumentReader.kt`; Test `pdf/DocumentReaderTest.kt` (JVM, fakes), `androidTest/.../OcrEngineTest.kt`

**Interfaces:**
- Consumes: `PdfTextExtractor`, `TextCleaner`, `AppLanguage`, `OcrScript`.
- Produces:
  - `class PageRasterizer(context: Context) { fun render(uri: Uri, pageIndex: Int, longEdgePx: Int = 2000): Bitmap }` (Android `PdfRenderer`; caller recycles).
  - `data class OcrResult(val text: String, val confidence: Float)`; `interface OcrEngine { suspend fun recognize(bitmap: Bitmap, script: OcrScript): OcrResult }`; `MlKitOcrEngine` implements it (confidence = mean of line confidences, 0f if none).
  - `interface LanguageDetector { suspend fun detect(text: String): AppLanguage? }`; `MlKitLanguageDetector` (null if undetermined or not in AppLanguage).
  - `data class ReadResult(val text: String, val language: AppLanguage?, val ocrPages: List<Int>, val lowConfidencePages: List<Int>)`
  - `class DocumentReader(extractor, rasterizer, ocr: OcrEngine, detector: LanguageDetector) { suspend fun read(uri: Uri, range: IntRange, password: String?, stripHeaders: Boolean, onProgress: (Float) -> Unit = {}): ReadResult }`
- Algorithm (not determined by the signature):
  1. A page needs OCR if its extracted text has < 20 non-whitespace chars.
  2. Script: if any text page exists, detect language from the text pages' first 5,000 chars → its `ocrScript`. If none, OCR the first OCR page with all 4 scripts, keep the one with the most non-whitespace chars × confidence.
  3. Page with OCR confidence < 0.6 → `lowConfidencePages`.
  4. Final `language` = detect on the first 5,000 chars of the full text.

- [ ] **Step 1: Failing tests** with fake OCR/detector: `textPagesSkipOcr`, `blankPageGetsOcr`, `fullyScannedPicksBestScript` (fake returns best text for CHINESE → script CHINESE used for all pages), `lowConfidenceFlagged` (0.5 → listed). Device: `OcrEngineTest.recognizesRenderedLatinText`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement; ML Kit recognizer per script, created lazily and reused.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: OCR and language detection for documents`.

---

## Milestone 2 — Voices, generation, playback, export

### Task 5: Data layer

**Files:** Create `data/AppDatabase.kt`, `data/entities/{DocumentEntity,ChunkEntity,SummaryEntity}.kt`, `data/daos/*.kt`, `data/SettingsStore.kt`, `data/DocumentRepository.kt`; Test `data/DocumentRepositoryTest.kt` (Robolectric, in-memory Room)

**Interfaces:**
- Produces:
  - `DocumentEntity(id: String /* sha256 of first 1 MiB + size */, uri: String, title: String, pageCount: Int, language: String?, available: Boolean, addedAt: Long)`
  - `ChunkEntity(jobId: String, index: Int, text: String, file: String?, done: Boolean)` PK (jobId, index)
  - `SummaryEntity(id: String, docId: String, length: SummaryLength, language: String, text: String, source: SummarySource, remoteId: String?, createdAt: Long)`; `enum class SummaryLength { SHORT, MEDIUM, DETAILED }`; `enum class SummarySource { ON_DEVICE, CLOUD }`
  - `fun jobId(docId: String, voiceId: String, range: IntRange): String` = `"$docId|$voiceId|${range.first}-${range.last}"`; summary audio uses `"sum:$summaryId|$voiceId"`.
  - `ChunkDao.observe(jobId): Flow<List<ChunkEntity>>`, `insertAll`, `markDone(jobId, index, file)`.
  - `SettingsStore` (DataStore) keys: `voiceFor(lang)`, `speed` (0.5–3.0, default 1.0), `pitch` (0.5–2.0, default 1.0), `stripHeaders` (default true), `defaultSummaryLength` (MEDIUM), `cloudConsent` (false), `kokoroRtf` (null).
  - `DocumentRepository.import(uri: Uri): DocumentEntity` (takes persistable read permission; re-import of the same id returns the existing row), `refreshAvailability()`.
- [ ] **Step 1: Failing tests:** `importIsIdempotent`, `missingUriMarksDocumentUnavailable` (revoked/deleted URI → `available = false`, no throw), `chunkFlowEmitsOnMarkDone`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: room data layer and settings`.

### Task 6: TtsEngine interface + system TTS

**Files:** Create `tts/TtsEngine.kt`, `tts/SystemTtsEngine.kt`, `audio/WavWriter.kt`; Test `audio/WavWriterTest.kt`, `androidTest/.../SystemTtsEngineTest.kt`

**Interfaces:**
- Produces:
  - `data class Voice(val id: String, val name: String, val language: AppLanguage, val engine: EngineKind)`; `enum class EngineKind { KOKORO, SYSTEM }`. Voice ids: `"kokoro:<speakerName>"`, `"system:<android voice name>"`.
  - `interface TtsEngine { val kind: EngineKind; suspend fun voices(): List<Voice>; suspend fun synthesizeToWav(text: String, voice: Voice, out: File) }` — writes a complete 16-bit mono PCM WAV to `out`.
  - `object WavWriter { fun write(samples: FloatArray, sampleRate: Int, out: File) }`
- [ ] **Step 1: Failing tests:** `WavWriterTest.headerAndLength` (1,000 samples at 24,000 Hz → file size 44 + 2,000 bytes, header says 24,000 Hz, mono, 16-bit; samples > 1.0 clamp). Device: `SystemTtsEngineTest.writesNonEmptyWav`.
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement `SystemTtsEngine` with `TextToSpeech.synthesizeToFile` and `UtteranceProgressListener`, awaited via `suspendCancellableCoroutine`. `voices()` filters `tts.voices` to locales in AppLanguage, excluding `isNetworkConnectionRequired`.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: tts engine interface and system tts`.

### Task 7: Voice pack (Play Asset Delivery)

**Files:** Create `android/voicepack/build.gradle.kts` (`com.android.asset-pack`, `deliveryType = "on-demand"`, packName `voicepack`), `scripts/fetch-voicepack.sh`, `tts/VoicePackManager.kt`; Modify `android/app/build.gradle.kts` (`assetPacks += ":voicepack"`); Test `tts/VoicePackManagerTest.kt`

**Interfaces:**
- Produces:
  - `sealed interface PackState { object NotInstalled; data class Downloading(val fraction: Float); data class Ready(val dir: File); data class Failed(val reason: String); object NeedsWifiConfirmation }`
  - `class VoicePackManager(context: Context, assetPackManager: AssetPackManager) { val state: StateFlow<PackState>; fun request(); }`
- [ ] **Step 1:** `fetch-voicepack.sh` downloads the sherpa-onnx `kokoro-int8-multi-lang-v1_0` release archive, verifies a pinned SHA-256, and unpacks into `voicepack/src/main/assets/kokoro/` (`model.int8.onnx`, `voices.bin`, `tokens.txt`, `espeak-ng-data/`, `lexicon-us-en.txt`, `lexicon-zh.txt`, `dict/`). Run it and check the files exist.
- [ ] **Step 2: Failing tests** with a fake `AssetPackManager` state stream: `mapsDownloadingFraction`, `completedGivesReadyWithAssetsPath`, `waitingForWifiMapsToConfirmation`, `failedCarriesErrorCode`.
- [ ] **Step 3:** Implement. Ready dir = `getPackLocation("voicepack").assetsPath()/kokoro`.
- [ ] **Step 4:** Run unit tests → PASS. Manual: `bundletool build-apks --local-testing` + install → pack downloads in Settings.
- [ ] **Step 5:** Commit `feat: kokoro voice pack via play asset delivery`.

### Task 8: Kokoro engine + engine selection

**Files:** Add sherpa-onnx release AAR to `android/app/libs/` (pinned version); Create `tts/KokoroVoices.kt`, `tts/KokoroEngine.kt`, `tts/EngineSelector.kt`; Test `tts/KokoroVoicesTest.kt`, `tts/EngineSelectorTest.kt`, `androidTest/.../KokoroEngineTest.kt`

**Interfaces:**
- Consumes: `TtsEngine`, `Voice`, `PackState`, `AppLanguage.kokoroLang`.
- Produces:
  - `object KokoroVoices { val names: List<String>; fun language(name: String): AppLanguage?; fun forLanguage(lang: AppLanguage): List<Voice> }` — `names` copied in speaker-id order from sherpa-onnx `scripts/kokoro/v1.0/generate_voices_bin.py` `id2speaker`; sid = index. Language from the name's first letter: a/b→EN, e→ES, f→FR, h→HI, i→IT, j→JA, p→PT, z→ZH.
  - `class KokoroEngine(packDir: File, lang: AppLanguage) : TtsEngine` — one native instance per language, closed via `close()`; config: `lang = kokoroLang` (ZH: `lang=""`, `lexicon="lexicon-us-en.txt,lexicon-zh.txt"`, `dictDir=dict`), `dataDir=espeak-ng-data`, `numThreads = min(4, availableProcessors)`, speed 1.0.
  - `class EngineSelector(pack: VoicePackManager, system: SystemTtsEngine, benchmark: suspend (KokoroEngine) -> Float, prefs: SettingsStore) { suspend fun engineFor(lang: AppLanguage?): Pair<TtsEngine, FallbackReason?> }`; `enum class FallbackReason { LANGUAGE_UNSUPPORTED, PACK_NOT_READY, DEVICE_TOO_SLOW, MODEL_LOAD_FAILED }`.
  - Benchmark = synthesis time ÷ audio duration for one fixed 20-word sentence; stored once in `SettingsStore.kokoroRtf`. RTF > 1.0 → DEVICE_TOO_SLOW.
- [ ] **Step 1: Failing tests:** `KokoroVoicesTest.languageFromPrefix` (`"ff_siwis"` → FR, `"jf_alpha"` → JA), `noJapaneseVoicesOffered` (`forLanguage(JA)` empty); `EngineSelectorTest.unsupportedLanguageRoutesToSystem` (null and JA → SYSTEM + LANGUAGE_UNSUPPORTED), `slowDeviceRoutesToSystem` (rtf 1.4), `packMissingRoutesToSystem`, `loadFailureRoutesToSystem` (factory throws), `fastDeviceUsesKokoro`. Device: `KokoroEngineTest.synthesizesEachSupportedLanguage` (one sentence per EN/ES/FR/HI/IT/PT/ZH → WAV > 1 s).
- [ ] **Step 2:** Run → FAIL.
- [ ] **Step 3:** Implement. Add R8 keep rule `-keep class com.k2fsa.sherpa.onnx.** { *; }`.
- [ ] **Step 4:** Run → PASS (device test on a phone).
- [ ] **Step 5:** Commit `feat: kokoro engine with system fallback`.

### Task 9: Chunk planning + generation worker

**Files:** Create `audio/ChunkPlanner.kt`, `audio/GenerationWorker.kt`; Modify `AndroidManifest.xml` (foreground service types, `POST_NOTIFICATIONS`); Test `audio/ChunkPlannerTest.kt`, `audio/GenerationWorkerTest.kt` (Robolectric + `TestListenableWorkerBuilder`, fake engine)

**Interfaces:**
- Consumes: `SentenceSplitter`, `EngineSelector`, `TtsEngine.synthesizeToWav`, `ChunkDao`.
- Produces:
  - `object ChunkPlanner { fun plan(sentences: List<String>, firstChunkSentences: Int = 2, maxChars: Int = 1500): List<String> }`
  - `GenerationWorker` (CoroutineWorker) input keys `KEY_JOB_ID`, `KEY_TEXT_FILE` (cleaned text in app files), `KEY_VOICE_ID`, `KEY_LANG`. Unique work name = jobId, `ExistingWorkPolicy.KEEP`.
  - `fun enqueueGeneration(context: Context, jobId: String, textFile: File, voice: Voice, lang: AppLanguage?)`
  - Output files: `filesDir/audio/<sha1(jobId)>/<index>.wav`. Write to `<index>.wav.tmp`, then rename; mark done only after the rename.
- [ ] **Step 1: Failing tests:** `firstChunkIsShort` (first chunk = 2 sentences), `chunksRespectMax`, `resumeSkipsCompletedChunks` (chunks 0–2 done → engine called only for 3+), `partialTmpFileIgnored` (stray `.tmp` deleted and regenerated), `cancelStopsBetweenChunks`, `progressNotificationUpdates` (`setForeground` called with progress).
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: resumable chunk generation worker`.

### Task 10: Playback service + export

**Files:** Create `player/PlaybackService.kt` (MediaSessionService + ExoPlayer), `player/PlayerController.kt`, `audio/Exporter.kt`; Test `player/PlaylistSyncTest.kt`, `androidTest/.../ExporterTest.kt`

**Interfaces:**
- Consumes: `ChunkDao.observe(jobId)`, `SettingsStore.speed/pitch`.
- Produces:
  - `class PlayerController(context: Context) { fun play(jobId: String, title: String); fun setSpeed(speed: Float); fun setPitch(pitch: Float); val state: StateFlow<PlayerUiState> }`; `PlayerUiState(jobId: String?, isPlaying: Boolean, positionMs: Long, generatedChunks: Int, totalChunks: Int, waitingForAudio: Boolean)`
  - `fun syncPlaylist(current: List<String>, done: List<ChunkEntity>): List<String>` (pure: returns files to append, in index order, only contiguous from the current end — never skips a gap).
  - `class Exporter(context: Context) { suspend fun export(jobId: String, title: String, speed: Float, pitch: Float, onProgress: (Float) -> Unit): Uri }` — Media3 Transformer `Composition` of all chunk WAVs in one sequence, `SonicAudioProcessor` with speed and pitch, AAC → `.m4a`, saved via `MediaStore.Audio` into `Music/PDF Audio/`. Requires every chunk done; otherwise throws `ExportNotReady(doneCount, total)`.
- [ ] **Step 1: Failing tests:** `appendsOnlyContiguous` (done = 0,1,3 → append 0,1), `noDuplicates`. Device: `ExporterTest.exportsPlayableM4a` (3 generated WAVs, 1.5× speed → output duration ≈ total ÷ 1.5 ± 5%).
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement; speed/pitch via `player.playbackParameters`; while the playlist end is reached and generation is still running → `waitingForAudio = true`. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: background playback and m4a export`.

---

## Milestone 3 — Screens

### Task 11: Library, document, player, settings screens

**Files:** Create `ui/library/LibraryScreen.kt`+`LibraryViewModel.kt`, `ui/document/DocumentScreen.kt`+`DocumentViewModel.kt`, `ui/player/PlayerScreen.kt`, `ui/settings/SettingsScreen.kt`+`SettingsViewModel.kt`, `ui/Nav.kt`; Test `ui/document/DocumentViewModelTest.kt`, `ui/library/LibraryViewModelTest.kt`

**Interfaces:**
- Consumes: `DocumentRepository`, `DocumentReader`, `EngineSelector`, `enqueueGeneration`, `PlayerController`, `Exporter`, `SettingsStore`, `VoicePackManager`.
- Produces: `DocumentUiState(doc, pageRange: IntRange, voices: List<Voice>, selectedVoice: Voice?, fallback: FallbackReason?, reading: Float?, lowConfidencePages: List<Int>, needsPassword: Boolean, error: String?)`.
- Screens:
  - **Library:** list + "Open PDF" (`ActivityResultContracts.OpenDocument(arrayOf("application/pdf"))`), unavailable docs greyed with "File no longer available".
  - **Document:** page range, voice picker grouped by language, fallback banner text per `FallbackReason`, low-OCR-confidence warning, buttons Listen / Export / Summarize.
  - **Player:** play/pause, seek, speed and pitch sliders (ranges per SettingsStore), "Generating 12/40".
  - **Settings:** voice pack status + download button, strip headers toggle, default summary length, cloud consent reset.
- [ ] **Step 1: Failing tests:** `passwordErrorSetsNeedsPassword`, `fallbackReasonShownForJapanese`, `listenEnqueuesThenPlays` (fake enqueuer called with jobId from `jobId(docId, voice.id, range)`), `LibraryViewModelTest.missingUriMarksDocumentUnavailable` (repository returns `available=false` → item state unavailable).
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. All tappable elements ≥ 48dp with `contentDescription` on icon buttons. **Step 4:** Run → PASS.
- [ ] **Step 5:** Manual: install on a phone, import a text PDF and a scanned PDF, listen, export, play from the notification with the screen off.
- [ ] **Step 6:** Commit `feat: core screens`.

---

## Milestone 4 — Summaries

### Task 12: Backend skeleton, prompt, token rules

**Files:** Create `backend/firebase.json`, `backend/firestore.rules` (deny all client reads/writes), `backend/functions/package.json`, `tsconfig.json`, `src/index.ts`, `src/prompt.ts`, `src/tokens.ts`; Test `functions/test/prompt.test.ts`, `functions/test/tokens.test.ts`

**Interfaces:**
- Produces:
  - `type SummaryLength = "short" | "medium" | "detailed"`; `const WORDS: Record<SummaryLength, number> = { short: 300, medium: 750, detailed: 2000 }`
  - `function buildSystemPrompt(length: SummaryLength, languageTag: string): string`
  - `function estimateTokens(text: string): number` (same formula as Android Task 2)
  - `function planRequest(text: string): { kind: "single" } | { kind: "mapReduce"; chunks: string[] } | { kind: "tooLong" }` — thresholds 400K / chunk 300K / reject > 1M; chunks split on paragraph boundaries.
- System prompt content (fixed copy): write in the language named by the tag; about N words; start with a one-line title; then flowing paragraphs meant to be listened to; no markdown, bullet symbols, tables, or URLs; cover the document's main argument and key facts; never invent facts. The document goes in the user message inside `<document>` tags.
- [ ] **Step 1: Failing tests:** `promptHasWordTargetAndLanguage` (`buildSystemPrompt("detailed","hi")` contains `"2000"` and `"Hindi"`), `estimateMatchesAndroid` (same vectors as Task 2), `planSingle`, `planMapReduceChunksUnder300k`, `planTooLong`.
- [ ] **Step 2:** `cd backend/functions && npx vitest run` → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(backend): prompt and token planning`.

### Task 13: `summarize` callable

**Files:** Create `src/summarize.ts`, `src/quota.ts`; Modify `src/index.ts`; Test `test/summarize.test.ts` (Anthropic client injected/mocked; Firestore emulator)

**Interfaces:**
- Consumes: `buildSystemPrompt`, `planRequest`.
- Produces: callable `summarize` (`onCall({ enforceAppCheck: true, secrets: ["ANTHROPIC_API_KEY"], timeoutSeconds: 540, memory: "1GiB" })`).
  - Request `{ text: string, docHash: string, length: SummaryLength, language: string }`; Response `{ summaryId: string, text: string, cached: boolean }`.
  - Errors: no auth → `unauthenticated`; empty text / bad length / unknown language → `invalid-argument`; tooLong → `out-of-range`; quota → `resource-exhausted`; refusal → `aborted` with `details: { reason: "refusal" }`; Anthropic 429/5xx after SDK retries → `unavailable`.
  - Cache doc `summaries/{docHash}_{length}_{language}` `{ text, createdAt }` → id = that key. Cache hit returns without calling Claude and without consuming quota.
  - `quota.ts`: `async function canSummarize(uid: string, isPro: boolean): Promise<boolean>`; `async function consume(uid: string): Promise<void>`; doc `usage/{uid}_{YYYYMM}` `{ count }`; limits 3 / 100. `isPro` = `pro/{uid}.expiry > now`.
  - Claude call: `client.messages.create({ model: "claude-haiku-5-5", max_tokens: 8000, system, messages: [{ role: "user", content: "<document>…</document>" }] })`; check `stop_reason === "refusal"` first. Map-reduce: summarize each chunk at "medium", then summarize the joined partial summaries at the requested length.
- [ ] **Step 1: Failing tests:** `returnsSummaryAndConsumesQuota`, `cacheHitSkipsClaudeAndQuota`, `refusalDoesNotConsumeQuota`, `quotaExhaustedReturnsResourceExhausted` (4th call this month, free user), `proLimitIs100`, `tooLongIsOutOfRange`, `mapReduceCallsClaudeChunksPlusOne`.
- [ ] **Step 2:** `firebase emulators:exec --only firestore "npx vitest run"` → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(backend): summarize callable with quota and cache`.

### Task 14: Purchases + reports (backend)

**Files:** Create `src/purchases.ts`, `src/report.ts`; Modify `src/index.ts`; Test `test/purchases.test.ts`, `test/report.test.ts`

**Interfaces:**
- Produces:
  - callable `verifyPurchase({ purchaseToken: string, productId: "pro_monthly" }) → { pro: boolean, expiry: number }` — calls androidpublisher v3 `purchases.subscriptionsv2.get(packageName, token)`; state `SUBSCRIPTION_STATE_ACTIVE` or `SUBSCRIPTION_STATE_IN_GRACE_PERIOD` → write `pro/{uid} { expiry, token }`. Package name from env param `PACKAGE_NAME`.
  - callable `reportSummary({ summaryId: string, reason: string }) → { ok: true }` → `reports/{auto}` `{ uid, summaryId, reason (≤500 chars), createdAt }`.
- [ ] **Step 1: Failing tests:** `activeSubscriptionGrantsPro`, `expiredDoesNotGrant`, `tokenReusedByOtherUidRejected` (a token already bound to another uid → `permission-denied`), `reportTruncatesReason`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Manual setup checklist in `backend/README.md`: Firebase project, Blaze plan, `firebase functions:secrets:set ANTHROPIC_API_KEY`, App Check + Play Integrity registration, Play Console API access for the functions service account, budget alerts on GCP and the Anthropic console.
- [ ] **Step 6:** Commit `feat(backend): purchase verification and reports`.

### Task 15: Summarizers on Android

**Files:** Create `summary/Summarizer.kt`, `summary/OnDeviceSummarizer.kt`, `summary/CloudSummarizer.kt`, `summary/SummaryRouter.kt`; Modify `AppContainer.kt` (Firebase init, App Check: Play Integrity in release, debug provider in debug, anonymous sign-in); Test `summary/SummaryRouterTest.kt`, `summary/CloudSummarizerTest.kt`

**Interfaces:**
- Consumes: `estimateTokens`, `AppLanguage`, `SummaryLength`, `SummaryEntity`, `SettingsStore.cloudConsent`.
- Produces:
  - `interface Summarizer { suspend fun summarize(text: String, docHash: String, length: SummaryLength, lang: AppLanguage): SummaryOutcome }`
  - `sealed interface SummaryOutcome { data class Ok(val text: String, val source: SummarySource, val remoteId: String?); object NeedsConsent; object NeedsInternet; object QuotaExhausted; object Refused; object TooLong; data class Failed(val message: String) }`
  - `OnDeviceSummarizer`: ML Kit `Summarization.getClient(SummarizerOptions(inputType = ARTICLE, outputType = THREE_BULLETS, language = EN|JA))`; `suspend fun eligible(text, length, lang): Boolean` per Global Constraints; joins bullets into sentences (strip bullet symbols) for listening.
  - `CloudSummarizer`: Firebase callable `summarize` with `.withTimeout(540, SECONDS)`; maps error codes 1:1 to `SummaryOutcome`; retries `unavailable` and network errors 3× with 2 s / 4 s / 8 s backoff.
  - `docHash` passed everywhere = `DocumentEntity.id`.
  - `SummaryRouter(onDevice, cloud, settings, connectivity)` implements `Summarizer`: on-device if eligible; else consent check → connectivity check → cloud. Saves `SummaryEntity`; returns cached local summary for the same (docId, length) first.
- [ ] **Step 1: Failing tests:** `shortEnglishShortDocGoesOnDevice`, `mediumGoesCloud`, `spanishGoesCloud`, `noConsentReturnsNeedsConsent`, `offlineShowsNeedsInternet` (not eligible + offline), `localCacheHitSkipsBoth`, `CloudSummarizerTest.mapsResourceExhausted`, `mapsAbortedRefusal`, `mapsOutOfRangeTooLong`, `retriesUnavailableThenSucceeds`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: on-device and cloud summarizers`.

### Task 16: Summary screen, billing, batch export

**Files:** Create `ui/summary/SummaryScreen.kt`+`SummaryViewModel.kt`, `billing/BillingRepository.kt`, `ui/settings/ProSection.kt`; Modify `LibraryScreen.kt` (multi-select "Export all", Pro only); Test `ui/summary/SummaryViewModelTest.kt`, `billing/BillingRepositoryTest.kt`

**Interfaces:**
- Consumes: `SummaryRouter`, `enqueueGeneration` (summary audio jobId `"sum:$summaryId|$voiceId"`), callables `verifyPurchase`, `reportSummary`.
- Produces: `BillingRepository { val isPro: StateFlow<Boolean>; fun launchPurchase(activity: Activity); suspend fun restore() }` — purchase → `verifyPurchase` → acknowledge only after the backend says `pro = true`.
- Summary screen: length chips (Short/Medium/Detailed, default from settings), source label ("On this phone" / "Cloud"), consent dialog with the exact spec copy: "Text from this PDF is sent to our server and Anthropic to create the summary. It isn't used to train models.", Listen button, Report menu (reason text field → `reportSummary`), error messages per `SummaryOutcome` (QuotaExhausted shows the Pro upsell).
- [ ] **Step 1: Failing tests:** `consentAcceptedRetriesSummary`, `consentDeclinedStaysOnDeviceOnly`, `quotaShowsUpsell`, `listenUsesSummaryJobId`, `reportCallsBackend`, `BillingRepositoryTest.acknowledgesOnlyAfterVerify`, `batchExportRequiresPro`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat: summary screen, pro subscription, batch export`.

---

## Milestone 5 — Release

### Task 17: Release build and store readiness

**Files:** Create `android/app/proguard-rules.pro` (keep rules: sherpa-onnx, PdfBox-Android `com.tom_roush.**`), `docs/privacy-policy.md`, `docs/play-data-safety.md`, `docs/release-checklist.md`

- [ ] **Step 1:** `./gradlew :app:bundleRelease` → AAB contains `voicepack` (check with `bundletool dump manifest --module voicepack`).
- [ ] **Step 2:** `bundletool build-apks --local-testing --bundle app-release.aab` → install on a low-end and a flagship phone. Run the full manual pass: text PDF, scanned PDF, password PDF, each of the 8 languages (JA shows system-voice banner), export, background playback, all three summary lengths, quota exhaustion, Pro purchase with a license tester, Report.
- [ ] **Step 3:** Privacy policy and Data safety answers: document text sent to the server and Anthropic only for cloud summaries with consent; summaries stored server-side; anonymous ID; purchase tokens.
- [ ] **Step 4:** `release-checklist.md`: replace applicationId, upload signing key, internal test → **closed test with 12 testers for 14 days** → production. Store copy must not claim instant whole-book export.
- [ ] **Step 5:** Commit `chore: release readiness`.
