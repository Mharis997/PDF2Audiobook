# PDF to Audio — Android App Design

Date: 2026-12-01 · Status: draft for approval (Q1–Q3 answered)

## 1. Intent

A Play Store app that turns PDFs into listenable audio and short spoken summaries.
Selling point against ElevenReader / Speechify / @Voice: **natural voices that run fully on the phone
(free, offline, private)**, plus **"hear a 10-minute summary of a 300-page book."**

## 2. Goals, non-goals, anti-goals

**Goals (v1)**
- Open a PDF (system file picker), extract text, read it aloud.
- Choose voice, speed, pitch, page range.
- Export full audio or the summary as an audio file.
- Summarize a PDF: on-device where the phone supports it, cloud otherwise.
- Listen to the summary in the chosen voice.
- Background playback with lock-screen / notification controls.
- Languages: **English, Spanish, French, Hindi, Italian, Japanese, Portuguese, Chinese** (UI, voices, OCR, summaries).
- Scanned PDFs via on-device OCR.
- Summary length choice: **Short / Medium / Detailed**.

**Non-goals (v1)** — candidates for later
- EPUB/DOCX/web pages, cloud library sync, accounts with email login, iOS.
- Highlight-as-you-read text view.

**Anti-goals** (failure even if it "works")
- Cloud API key shipped in the APK.
- A free user able to run up unbounded cloud cost.
- Uploading document text without the user's explicit consent.
- Blocking the UI or getting killed by Android mid-conversion and losing work.

## 3. Constraints

- Kotlin, Jetpack Compose, Material 3. minSdk 26, targetSdk = Play's current requirement.
- Play: new personal developer accounts need a 14-day closed test with 12 testers before production.
- Play AI-Generated Content policy: in-app way to report offensive summary output.
- Play Data safety + privacy policy must disclose that cloud summaries send document text to a third party.
- On-device neural TTS is slower than playback on mid/low phones. A 300-page book ≈ 8–10 h of audio;
  full export can take hours. Design must not assume instant conversion.

## 4. Approaches considered

**Voices** — A: Android built-in TTS only (free, average quality, nothing distinctive). B: paid cloud voices
(best quality, needs server + billing, competes head-on with ElevenReader). **C (chosen): on-device neural voices
(Kokoro via sherpa-onnx), built-in Android TTS as fallback.** Chosen for $0 running cost, offline, privacy, and
a clear differentiator.

**Summaries** — 1: cloud only. 2: on-device only (Gemini Nano via ML Kit GenAI; flagships only, short inputs).
**3 (chosen): on-device where supported and the text fits, cloud otherwise.** Chosen to keep cost near zero on
capable phones while working on every phone.

## 5. Design

### 5.1 Modules (single app module, packages)

| Package | Responsibility |
|---|---|
| `pdf` | Text extraction (PdfBox-Android), page ranges, cleanup (headers/footers/hyphenation). Pages with no text layer → render with `PdfRenderer` → OCR |
| `ocr` | ML Kit Text Recognition v2, on-device: Latin (EN/ES/FR/IT/PT), Devanagari (HI), Japanese, Chinese script models |
| `lang` | ML Kit Language ID on-device → picks voice language and OCR script model |
| `tts` | `TtsEngine` interface with two impls: `KokoroEngine` (sherpa-onnx) and `SystemTtsEngine` (`android.speech.tts`). Sentence splitting, PCM output |
| `audio` | Encode PCM → M4A/AAC via `MediaCodec` + `MediaMuxer`; write to app storage, share/save via `MediaStore` |
| `player` | Media3 ExoPlayer + `MediaSessionService` (background playback, notification, lock screen) |
| `summary` | `Summarizer` interface: `OnDeviceSummarizer` (ML Kit GenAI Summarization) and `CloudSummarizer` (calls backend) + routing |
| `billing` | Google Play Billing: "Pro" subscription |
| `ui` | Compose screens: Library, Document, Player, Settings, Voice picker |
| `data` | Room DB: documents, extracted text cache, generated audio files, summaries, settings (DataStore) |

### 5.2 Text-to-speech

- **Kokoro int8 model** (~100 MB) delivered by **Play Asset Delivery on-demand pack**, downloaded on first use
  with progress UI. Install stays small; no third-party hosting.
- Device check on first run: benchmark one sentence; if real-time factor is too slow, or the model fails to load,
  or the document language isn't supported by Kokoro → default to `SystemTtsEngine` and tell the user why.
- **Listen now** = streaming: synthesize sentence by sentence ahead of the play head, so playback starts in seconds.
- **Export** = long job in a `WorkManager` worker running as a foreground service
  (`FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING` on Android 15+, `dataSync` below), with progress notification,
  resumable by chapter/page chunk so a kill doesn't lose done work.
- Settings: voice (Kokoro voice list or system voices), speed and pitch (applied at playback via ExoPlayer
  `PlaybackParameters` — instant, no regeneration; export bakes speed in), page range, skip headers/footers.

### 5.3 Summaries

Routing rule:
1. If ML Kit GenAI summarization reports the feature available **and** the text fits its input limit → on-device.
2. Otherwise → cloud, subject to consent and quota.
3. Offline and on-device unavailable → show "needs internet on this phone".

Long documents in cloud: send extracted text (not the PDF) in one request; cap input at ~400K tokens
(~600 pages); larger documents are summarized per chunk then combined.

Summary lengths (user picks each time, default remembered):

| Length | Words | Listen time |
|---|---|---|
| Short | ~300 | ~2 min |
| Medium | ~750 | ~5 min |
| Detailed | ~2,000 | ~13 min |

Summaries are written in the document's language. Each length is cached separately per document.

On-device (ML Kit GenAI Summarization, verified 2026-12-01): languages EN/JA/KO only, input < 4,000 tokens
(~3,000 English words) and > 400 chars, output 1–3 bullets. So on-device runs **only** for a Short summary of a
short EN or JA document on a supported phone; it yields 3 bullets (shorter than cloud Short). Everything else → cloud.
Every summary screen has a **Report** action (Play policy) that sends the summary ID + reason to the backend.

### 5.4 Backend (for cloud summaries only)

- **Firebase**: Cloud Functions (TypeScript), Anonymous Auth (stable user ID, no login screen),
  **App Check with Play Integrity** (only genuine app installs can call), Firestore (quota counters, reports).
- Function `summarize(text, docHash)`: verify App Check + auth → check quota → call Claude → store result keyed by
  `docHash` for re-download → return.
- Model: **Claude Haiku 5.5** (`claude-haiku-5-5`). Cost ≈ $0.002 per 20-page paper, ≈ $0.10 per 300-page book.
  Handle `stop_reason: "refusal"` → user-facing error, no charge to quota.
- Anthropic API key in Secret Manager. Never in the app.
- Pro status verified server-side with the Play Developer API (`purchases.subscriptionsv2`), cached per user.
- Quota: Free = 3 cloud summaries / month. Pro = fair-use cap 100 / month. Per-user and global daily spend
  alarms (budget alert on the Anthropic and GCP side).

### 5.5 Monetization

- Free: unlimited listening and export with all voices; on-device summaries unlimited; 3 cloud summaries / month.
- Pro (subscription): unlimited-ish cloud summaries (fair-use cap), batch export of multiple PDFs.
- Price set in Play Console; not a code decision.

### 5.6 Privacy

- First cloud summary shows a one-time consent dialog: "Text from this PDF is sent to our server and Anthropic to
  create the summary. It isn't used to train models." Decline → on-device only.
- Server stores summaries, not source text. Privacy policy + Data safety form reflect this.

### 5.7 Error handling

- Encrypted/password PDFs: prompt for password (PdfBox supports), or clear error.
- No-text pages: OCR'd; OCR confidence low → warn the user the audio may contain errors.
- Mixed-language or unsupported-language documents: use the dominant supported language; otherwise system TTS.
- Model download failure / low storage: retry + fallback to system TTS.
- Network failure on cloud summary: retry with backoff; quota only decremented on success.

### 5.8 Testing

- Unit: text cleanup, sentence splitter, summary routing, quota logic (backend, emulator suite).
- Instrumented: Kokoro synth of a sentence produces non-empty PCM; M4A encoder round-trip; one end-to-end
  PDF → audio file on an emulator.
- Manual on real low-end + flagship devices before closed test.

## 6. Left to the builder

Exact Kokoro voice subset to ship, UI layout details, chunk sizes, prompt wording for summaries,
icon/branding, Room schema.

## 7. Calls made by the designer (not yet confirmed by Haris)

- Firebase as backend; Anonymous Auth (no login).
- Claude Haiku 5.5 for cloud summaries.
- M4A/AAC export (native encoder; MP3 needs an extra library).
- Speed/pitch at playback rather than at synthesis.
- Play Asset Delivery for the voice model.
- Free = 3 cloud summaries/month; Pro subscription.
- OCR via ML Kit (on-device, free) rather than cloud OCR.
- Summary word targets for Short/Medium/Detailed.

## 8. Decisions from Haris

- **Q1 Languages:** English, Spanish, French, Hindi, Italian, Japanese, Portuguese, Chinese.
  Verified 2026-12-01: sherpa-onnx Kokoro v1.0 supports en, es, fr, hi, it, pt-br (espeak) and zh (lexicon).
  **Japanese is not supported by sherpa-onnx's Kokoro front-end → Japanese uses system TTS.**
- **Q2 Summary length:** user chooses Short / Medium / Detailed.
- **Q3 Scanned PDFs:** in v1 (on-device OCR).
