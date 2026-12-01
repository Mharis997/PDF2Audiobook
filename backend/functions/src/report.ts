import { FieldValue, type Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";

/** Play AI-content policy: users can flag a generated summary. Stored for review. */
export async function reportSummaryCore(db: Firestore, uid: string | undefined, data: unknown, now?: () => Date): Promise<{ ok: true }> {
  if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
  const { summaryId, reason } = (data ?? {}) as Record<string, unknown>;
  if (typeof summaryId !== "string" || !summaryId || summaryId.length > 200) throw new HttpsError("invalid-argument", "Bad summary id.");
  await db.collection("reports").add({
    uid,
    summaryId,
    reason: typeof reason === "string" ? reason.trim().slice(0, 500) : "",
    createdAt: now ? now() : FieldValue.serverTimestamp(),
  });
  return { ok: true };
}
