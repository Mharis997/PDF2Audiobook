import { createHash } from "node:crypto";
import { FieldValue, type Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import type { ClaudeCall } from "./claude.js";
import { buildSystemPrompt, isSummaryLength, languageName, type SummaryLength } from "./prompt.js";
import { isPro, refund, reserve } from "./quota.js";
import { planRequest } from "./tokens.js";

export interface SummarizeDeps {
  db: Firestore;
  claude: ClaudeCall;
  now?: () => Date;
}

export interface SummarizeResult {
  summaryId: string;
  text: string;
  cached: boolean;
}

export async function summarizeCore(deps: SummarizeDeps, uid: string | undefined, data: unknown): Promise<SummarizeResult> {
  if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
  // A client "docHash" may be sent but is ignored: the cache key must come from the text itself.
  const { text, length, language } = (data ?? {}) as Record<string, unknown>;
  if (typeof text !== "string" || !text.trim()) throw new HttpsError("invalid-argument", "No text to summarize.");
  if (!isSummaryLength(length)) throw new HttpsError("invalid-argument", "Bad summary length.");
  if (typeof language !== "string" || !languageName(language)) throw new HttpsError("invalid-argument", "Unsupported language.");
  const lang = language.split(/[-_]/)[0].toLowerCase();

  const plan = planRequest(text);
  if (plan.kind === "tooLong") throw new HttpsError("out-of-range", "This document is too long. Pick a page range.");

  // Same text, length and language → same summary, for every user: free and instant.
  const summaryId = `${createHash("sha256").update(text).digest("hex")}_${length}_${lang}`;
  const cacheRef = deps.db.doc(`summaries/${summaryId}`);
  const cached = (await cacheRef.get()).data();
  if (typeof cached?.text === "string") return { summaryId, text: cached.text, cached: true };

  const now = (deps.now ?? (() => new Date()))();
  if (!(await reserve(deps.db, uid, await isPro(deps.db, uid, now), now))) {
    throw new HttpsError("resource-exhausted", "Monthly cloud summary limit reached.");
  }

  const call = async (len: SummaryLength, doc: string) => {
    const out = await deps.claude(buildSystemPrompt(len, lang), doc);
    if (out.stopReason === "refusal") throw new HttpsError("aborted", "This document can't be summarized.", { reason: "refusal" });
    if (!out.text) throw new HttpsError("internal", "Empty summary.");
    return out.text;
  };
  let summary: string;
  try {
    summary =
      plan.kind === "single"
        ? await call(length, text)
        : await call(length, (await Promise.all(plan.chunks.map((c) => call("medium", c)))).join("\n\n"));
  } catch (e) {
    await refund(deps.db, uid, now);
    throw e;
  }
  await cacheRef.set({ text: summary, length, language: lang, createdAt: FieldValue.serverTimestamp() });
  return { summaryId, text: summary, cached: false };
}
