import { initializeApp, getApps } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import { beforeEach, describe, expect, it } from "vitest";
import { type PlaySubscription, verifyPurchaseCore } from "../src/purchases.js";
import { reportSummaryCore } from "../src/report.js";

const PROJECT = "demo-pdfaudio";
const emulator = process.env.FIRESTORE_EMULATOR_HOST;
const db = emulator ? ((getApps().length ? getApps()[0] : initializeApp({ projectId: PROJECT })), getFirestore()) : (undefined as never);
const NOW = new Date("2026-12-15T10:00:00Z");
const FUTURE = "2027-01-15T10:00:00Z";

function play(sub: PlaySubscription) {
  const asked: string[] = [];
  return { asked, get: async (pkg: string, token: string) => (asked.push(`${pkg}:${token}`), sub) };
}
const active: PlaySubscription = { subscriptionState: "SUBSCRIPTION_STATE_ACTIVE", lineItems: [{ productId: "pro_monthly", expiryTime: FUTURE }] };
const deps = (get: (p: string, t: string) => Promise<PlaySubscription>) => ({ db, getSubscription: get, packageName: "app.pdfaudio", now: () => NOW });
const req = (token = "tok-1") => ({ purchaseToken: token, productId: "pro_monthly" });
const code = (p: Promise<unknown>) => p.then(() => "ok", (e: HttpsError) => e.code);

describe.skipIf(!emulator)("verifyPurchase + reportSummary (Firestore emulator)", () => {
  beforeEach(async () => {
    await fetch(`http://${emulator}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  });

  it("activeSubscriptionGrantsPro", async () => {
    const p = play(active);
    expect(await verifyPurchaseCore(deps(p.get), "u1", req())).toEqual({ pro: true, expiry: Date.parse(FUTURE) });
    expect(p.asked).toEqual(["app.pdfaudio:tok-1"]);
    expect((await db.doc("pro/u1").get()).data()?.expiry).toBe(Date.parse(FUTURE));
  });

  it("gracePeriodGrantsPro", async () => {
    const sub = { ...active, subscriptionState: "SUBSCRIPTION_STATE_IN_GRACE_PERIOD" };
    expect((await verifyPurchaseCore(deps(play(sub).get), "u1", req())).pro).toBe(true);
  });

  it("expiredDoesNotGrant", async () => {
    const sub = { subscriptionState: "SUBSCRIPTION_STATE_EXPIRED", lineItems: [{ productId: "pro_monthly", expiryTime: "2026-11-01T00:00:00Z" }] };
    expect((await verifyPurchaseCore(deps(play(sub).get), "u1", req())).pro).toBe(false);
    expect((await db.doc("pro/u1").get()).exists).toBe(false);
  });

  it("tokenReusedByOtherUidRejected", async () => {
    await verifyPurchaseCore(deps(play(active).get), "u1", req("shared"));
    expect(await code(verifyPurchaseCore(deps(play(active).get), "u2", req("shared")))).toBe("permission-denied");
    expect((await db.doc("pro/u2").get()).exists).toBe(false);
    expect(await code(verifyPurchaseCore(deps(play(active).get), "u1", req("shared")))).toBe("ok"); // same user may re-verify
  });

  it("rejectsBadPurchaseInput", async () => {
    const d = deps(play(active).get);
    expect(await code(verifyPurchaseCore(d, undefined, req()))).toBe("unauthenticated");
    expect(await code(verifyPurchaseCore(d, "u1", { purchaseToken: "", productId: "pro_monthly" }))).toBe("invalid-argument");
    expect(await code(verifyPurchaseCore(d, "u1", { purchaseToken: "t", productId: "other" }))).toBe("invalid-argument");
  });

  it("reportTruncatesReason", async () => {
    await reportSummaryCore(db, "u1", { summaryId: "s1", reason: "x".repeat(800) }, () => NOW);
    const docs = (await db.collection("reports").get()).docs.map((d) => d.data());
    expect(docs).toHaveLength(1);
    expect(docs[0]).toMatchObject({ uid: "u1", summaryId: "s1" });
    expect(docs[0].reason).toHaveLength(500);
  });

  it("reportNeedsAuthAndSummaryId", async () => {
    expect(await code(reportSummaryCore(db, undefined, { summaryId: "s1", reason: "r" }))).toBe("unauthenticated");
    expect(await code(reportSummaryCore(db, "u1", { summaryId: "", reason: "r" }))).toBe("invalid-argument");
  });
});
