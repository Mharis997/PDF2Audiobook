# Play Console — Data safety answers

How to fill in **App content → Data safety** for this build. Re-check if features change. Definitions follow Google's form: data handled by a **service provider on your behalf** (Firebase, Anthropic) counts as *collected*, not *shared*.

## Overview questions

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **Yes** |
| Is all of the user data collected by your app encrypted in transit? | **Yes** (HTTPS only) |
| Do you provide a way for users to request that their data is deleted? | **Yes** (email address in the privacy policy) |

## Data types

| Data type (Play category) | Collected | Shared | Optional? | Processed ephemerally? | Purposes |
|---|---|---|---|---|---|
| **App activity → Other user-generated content** (document text for cloud summaries; summary reports) | Yes | No | **Optional** (consent dialog; Settings switch) | Text: **Yes** (not stored by us). Reports: No | App functionality |
| **App info and performance → Other** (none) | No | — | — | — | — |
| **Device or other IDs** (anonymous Firebase ID, App Check attestation) | Yes | No | Required for cloud features | No | App functionality, Fraud prevention, security and compliance |
| **Financial info → Purchase history** (Pro purchase token) | Yes | No | Optional (only Pro buyers) | No | App functionality |

Not collected: location, contacts, personal info (name, email, phone), files/docs metadata, audio recordings, photos, health, messages, web history, crash logs, diagnostics, advertising ID.

## Things to confirm before submitting

- [ ] Anthropic's current API retention terms; if text is retained by the provider beyond the request, reconsider the "processed ephemerally" answer.
- [ ] No analytics/crash SDK added since this was written (Firebase Analytics and Crashlytics are **not** included; adding them changes these answers).
- [ ] Privacy policy URL is public and matches this table.
