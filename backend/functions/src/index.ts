import Anthropic from "@anthropic-ai/sdk";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { defineSecret } from "firebase-functions/params";
import { setGlobalOptions } from "firebase-functions/v2";
import { onCall } from "firebase-functions/v2/https";
import { makeClaude } from "./claude.js";
import { summarizeCore } from "./summarize.js";

initializeApp();
setGlobalOptions({ region: "us-central1", maxInstances: 10 });

const anthropicKey = defineSecret("ANTHROPIC_API_KEY");

export const summarize = onCall(
  { enforceAppCheck: true, secrets: [anthropicKey], timeoutSeconds: 540, memory: "1GiB" },
  (request) =>
    summarizeCore(
      { db: getFirestore(), claude: makeClaude(new Anthropic({ apiKey: anthropicKey.value() })) },
      request.auth?.uid,
      request.data,
    ),
);
