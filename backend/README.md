# PDF Audio backend

Firebase Cloud Functions for **cloud summaries** and **Pro purchases**. Nothing else in the app needs a server.

| Function | Called by | Does |
|---|---|---|
| `summarize` | Summary screen | Checks quota, calls Claude Haiku 5.5, caches the result per document + length + language |
| `verifyPurchase` | Pro purchase | Verifies the Play subscription server-side, grants Pro until it expires |
| `reportSummary` | Report menu | Stores a user's report of a bad summary (Play AI-content policy) |

All three require **App Check (Play Integrity)** and an **anonymous Firebase Auth** user. Firestore is closed to clients (`firestore.rules` denies everything); only the functions read and write it.

## Test

```bash
cd backend/functions
npm install
npm run test:emulator   # all tests, using the local Firestore emulator (needs Java 11+)
```

`npm test` alone skips the Firestore-backed tests.

## One-time setup

1. **Firebase project.** Create one at console.firebase.google.com and switch it to the **Blaze** plan (Functions need it). Then link this folder:
   ```bash
   cd backend && npx firebase use --add
   ```
2. **Android app.** In Project settings, add an Android app with your final `applicationId`. Download `google-services.json` into `android/app/` (it's git-ignored).
3. **Anonymous sign-in.** Authentication → Sign-in method → enable **Anonymous**.
4. **App Check.** App Check → register the Android app with **Play Integrity**, add your signing certificate SHA-256 (Play Console → App integrity). For debug builds, register the debug token that appears in Logcat.
5. **Anthropic key.** Store it as a secret, never in code:
   ```bash
   npx firebase functions:secrets:set ANTHROPIC_API_KEY
   ```
6. **Package name.** Set `PACKAGE_NAME` to your `applicationId` when the deploy prompts for it (stored in `functions/.env.<project>`).
7. **Play Console API access.** Play Console → Users and permissions → invite the functions service account (`<project-id>@appspot.gserviceaccount.com` for gen-2 default, or the one shown in Cloud Run) with **View financial data, orders and cancellation survey responses** and **Manage orders and subscriptions**.
8. **Subscription product.** Play Console → Monetize → Subscriptions → create `pro_monthly`.
9. **Budget alerts.** Set a monthly budget alert in Google Cloud Billing and a spend limit in the Anthropic Console.
10. **Deploy.**
    ```bash
    npx firebase deploy --only functions,firestore:rules
    ```

## Limits

- Free: 3 cloud summaries per calendar month (UTC). Pro: 100. Cached and on-device summaries don't count.
- Documents up to ~400K tokens go in one request; up to ~1M are summarized in parts; longer ones are rejected (the app asks for a page range).
