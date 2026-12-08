# Release checklist — PDF Audio

Work top to bottom. Items marked **(device)** need a real phone; they could not be run where this app was built.

## 1. Identity and signing
- [ ] Replace the placeholder `applicationId` / `namespace` `app.pdfaudio` in `android/app/build.gradle.kts` with your final id (it can never change after the first upload). Update `PACKAGE_NAME` for the backend to match.
- [ ] Create an upload key (`keytool -genkeypair ...`), add a `release` signing config that reads it from `~/.gradle/gradle.properties` or environment variables (never commit it), and enrol in **Play App Signing**.
- [ ] Pick the final app name (currently "PDF Audio") and check the launcher icon on a phone, light and dark themed icons.

## 2. Firebase and backend
- [ ] Follow `backend/README.md` steps 1–10 (project, Blaze plan, anonymous auth, App Check with the **Play App Signing** SHA-256, Anthropic key secret, Play API access, `pro_monthly`, budget alerts, deploy).
- [ ] Put `google-services.json` in `android/app/` (git-ignored).
- [ ] `cd backend/functions && npm run test:emulator` → all tests pass.

## 3. Build
- [ ] `scripts/fetch-voicepack.sh` (downloads the ~163 MB voice model; SHA-256 checked).
- [ ] Before any sherpa-onnx version change: `python3 scripts/check-kokoro.py android/voicepack/src/main/assets/kokoro` must print `ok` for all 7 languages (2.x silently mutes five of them).
- [ ] `cd android && ./gradlew :app:testDebugUnitTest :app:bundleRelease`.

## 4. Test on real phones **(device)** — one low-end, one flagship
Install with `bundletool build-apks --local-testing --bundle app-release.aab --output app.apks && bundletool install-apks --apks app.apks`.
- [ ] `./gradlew :app:connectedDebugAndroidTest` (large-PDF memory, OCR, system TTS, Kokoro per language, M4A export).
- [ ] Settings → download natural voices (Wi-Fi and mobile-data confirmation paths).
- [ ] Text PDF, scanned PDF, password PDF, a 300+ page book.
- [ ] Each language: EN, ES, FR, HI, IT, PT, ZH use natural voices; **JA shows the "phone voice" banner**. Have a native speaker judge each non-English voice.
- [ ] Note how fast natural voices run (the app falls back to the phone voice when slower than real time). If mid-range phones all fall back, revisit the threshold or thread count.
- [ ] Listen with the screen off; lock-screen controls; unplug headphones (pauses); speed and pitch.
- [ ] Kill the app mid-generation → reopen → generation resumes, nothing replays twice.
- [ ] Export (Android 10+ and, if you support it, Android 8/9 storage permission).
- [ ] Summaries: Short/Medium/Detailed, consent dialog, cloud and on-device sources, Report, 4th free summary shows the Pro upsell.
- [ ] Pro with a **license tester**: buy, restore after reinstall, batch export of 3 PDFs.

## 5. Play Console
- [ ] Store listing. Don't promise "instant whole-book audio": exporting a long book with natural voices takes hours on most phones.
- [ ] Privacy policy URL (`docs/privacy-policy.md`, hosted publicly), Data safety (`docs/play-data-safety.md`), content rating, target audience, ads declaration (none).
- [ ] AI-generated content: summaries have an in-app Report option.
- [ ] Internal testing track → **closed test with at least 12 testers for 14 days** (required for new personal developer accounts) → production.

## Known limits to decide on
- Reinstalling gives a new anonymous ID; a Pro subscription bound to the old ID is refused on "Restore". Fix before launch by allowing rebinding for the same Play account, or by adding Google sign-in.
- Android 15 limits long background generation to ~6 h per day; very long books continue the next time.
- On-device summaries (Gemini Nano) only cover Short summaries of short English/Japanese documents on supported phones.
