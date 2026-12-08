import Anthropic from "@anthropic-ai/sdk";
import { androidpublisher, auth } from "@googleapis/androidpublisher";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { defineSecret, defineString } from "firebase-functions/params";
import { setGlobalOptions } from "firebase-functions/v2";
import { onCall } from "firebase-functions/v2/https";
import { makeClaude } from "./claude.js";
import { verifyPurchaseCore } from "./purchases.js";
import { reportSummaryCore } from "./report.js";
import { summarizeCore } from "./summarize.js";

initializeApp();
setGlobalOptions({ region: "us-central1", maxInstances: 10 });

const anthropicKey = defineSecret("ANTHROPIC_API_KEY");
const packageName = defineString("PACKAGE_NAME", { description: "Android applicationId, e.g. app.pdfaudio" });

export const summarize = onCall(
  { enforceAppCheck: true, consumeAppCheckToken: true, secrets: [anthropicKey], timeoutSeconds: 540, memory: "1GiB" },
  (request) =>
    summarizeCore(
      { db: getFirestore(), claude: makeClaude(new Anthropic({ apiKey: anthropicKey.value() })) },
      request.auth?.uid,
      request.data,
    ),
);

export const verifyPurchase = onCall({ enforceAppCheck: true, consumeAppCheckToken: true }, (request) => {
  // Uses the function's service account; it needs Play Console API access (see backend/README.md).
  const play = androidpublisher({ version: "v3", auth: new auth.GoogleAuth({ scopes: ["https://www.googleapis.com/auth/androidpublisher"] }) });
  return verifyPurchaseCore(
    {
      db: getFirestore(),
      packageName: packageName.value(),
      getSubscription: async (pkg, token) => (await play.purchases.subscriptionsv2.get({ packageName: pkg, token })).data,
    },
    request.auth?.uid,
    request.data,
  );
});

export const reportSummary = onCall({ enforceAppCheck: true, consumeAppCheckToken: true }, (request) => reportSummaryCore(getFirestore(), request.auth?.uid, request.data));
