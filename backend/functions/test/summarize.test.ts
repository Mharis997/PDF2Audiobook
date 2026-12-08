import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import { beforeEach, describe, expect, it } from "vitest";
import type { ClaudeCall } from "../src/claude.js";
import { summarizeCore } from "../src/summarize.js";

const PROJECT = "demo-pdfaudio";
const emulator = process.env.FIRESTORE_EMULATOR_HOST;
const db = emulator ? (initializeApp({ projectId: PROJECT }), getFirestore()) : (undefined as never);
const HASH = "a".repeat(64);
const NOW = new Date("2026-12-15T10:00:00Z");

function fakeClaude(reply: { stopReason?: string; text?: string } = {}) {
  const calls: { system: string; document: string }[] = [];
  const claude: ClaudeCall = async (system, document) => {
    calls.push({ system, document });
    return { stopReason: reply.stopReason ?? "end_turn", text: reply.text ?? `Summary ${calls.length}` };
  };
  return { claude, calls };
}

const req = (over: Record<string, unknown> = {}) => ({ text: "A document about rivers. ".repeat(50), docHash: HASH, length: "medium", language: "en", ...over });
const usage = async (uid: string) => (await db.doc(`usage/${uid}_202612`).get()).data()?.count ?? 0;
const code = async (p: Promise<unknown>) => p.then(() => "ok", (e: HttpsError) => e.code);

describe.skipIf(!emulator)("summarize (Firestore emulator)", () => {
  beforeEach(async () => {
    await fetch(`http://${emulator}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  });

  it("returnsSummaryAndConsumesQuota", async () => {
    const { claude, calls } = fakeClaude({ text: "Rivers summary." });
    const res = await summarizeCore({ db, claude, now: () => NOW }, "u1", req());
    expect(res.summaryId).toMatch(/^[0-9a-f]{64}_medium_en$/);
    expect(res).toMatchObject({ text: "Rivers summary.", cached: false });
    expect(calls).toHaveLength(1);
    expect(calls[0].system).toContain("750");
    expect(await usage("u1")).toBe(1);
  });

  it("cacheHitSkipsClaudeAndQuota", async () => {
    await summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req());
    const { claude, calls } = fakeClaude();
    const res = await summarizeCore({ db, claude, now: () => NOW }, "u2", req());
    expect(res.cached).toBe(true);
    expect(calls).toHaveLength(0);
    expect(await usage("u2")).toBe(0);
  });

  it("refusalDoesNotConsumeQuota", async () => {
    const { claude } = fakeClaude({ stopReason: "refusal", text: "" });
    const err = await summarizeCore({ db, claude, now: () => NOW }, "u1", req()).catch((e: HttpsError) => e);
    expect((err as HttpsError).code).toBe("aborted");
    expect((err as HttpsError).details).toEqual({ reason: "refusal" });
    expect(await usage("u1")).toBe(0);
  });

  it("quotaExhaustedReturnsResourceExhausted", async () => {
    for (let i = 0; i < 3; i++) await summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req({ text: `Doc number ${i}. `.repeat(60) }));
    expect(await code(summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req({ text: "Another document. ".repeat(60) })))).toBe("resource-exhausted");
  });

  it("quotaResetsNextMonth", async () => {
    await db.doc("usage/u1_202612").set({ count: 3 });
    const january = () => new Date("2027-01-02T00:00:00Z");
    expect(await code(summarizeCore({ db, claude: fakeClaude().claude, now: january }, "u1", req()))).toBe("ok");
  });

  it("proLimitIs100", async () => {
    await db.doc("pro/u1").set({ expiry: NOW.getTime() + 86_400_000 });
    await db.doc("usage/u1_202612").set({ count: 99 });
    expect(await code(summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req()))).toBe("ok");
    expect(await code(summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req({ text: "Yet another document. ".repeat(60) })))).toBe("resource-exhausted");
  });

  it("expiredProIsFree", async () => {
    await db.doc("pro/u1").set({ expiry: NOW.getTime() - 1 });
    await db.doc("usage/u1_202612").set({ count: 3 });
    expect(await code(summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req()))).toBe("resource-exhausted");
  });

  it("tooLongIsOutOfRange", async () => {
    const text = "word ".repeat(900_000); // ~1.1M tokens
    expect(await code(summarizeCore({ db, claude: fakeClaude().claude, now: () => NOW }, "u1", req({ text })))).toBe("out-of-range");
  });

  it("mapReduceCallsClaudeChunksPlusOne", async () => {
    const para = "word ".repeat(160_000).trim(); // ~200K tokens each
    const text = [para, para, para].join("\n\n"); // ~600K tokens -> 3 chunks
    const { claude, calls } = fakeClaude();
    await summarizeCore({ db, claude, now: () => NOW }, "u1", req({ text, length: "short" }));
    expect(calls).toHaveLength(4);
    expect(calls[3].system).toContain("300");
    expect(calls[3].document).toContain("Summary 1");
    expect(await usage("u1")).toBe(1);
  });

  it("rejectsBadInput", async () => {
    const deps = { db, claude: fakeClaude().claude, now: () => NOW };
    expect(await code(summarizeCore(deps, undefined, req()))).toBe("unauthenticated");
    expect(await code(summarizeCore(deps, "u1", req({ text: "   " })))).toBe("invalid-argument");
    expect(await code(summarizeCore(deps, "u1", req({ length: "huge" })))).toBe("invalid-argument");
    expect(await code(summarizeCore(deps, "u1", req({ language: "de" })))).toBe("invalid-argument");
  });

  it("sameDocHashDifferentTextMisses (cache is keyed by text, not the client's id)", async () => {
    await summarizeCore({ db, claude: fakeClaude({ text: "Chapter one." }).claude, now: () => NOW }, "u1", req({ text: "Chapter one text. ".repeat(40) }));
    const { claude, calls } = fakeClaude({ text: "Whole book." });
    const res = await summarizeCore({ db, claude, now: () => NOW }, "u2", req({ text: "The whole book text. ".repeat(40) }));
    expect(calls).toHaveLength(1);
    expect(res).toMatchObject({ text: "Whole book.", cached: false });
  });

  it("parallelRequestsCannotExceedQuota", async () => {
    const slow: ClaudeCall = async () => (await new Promise((r) => setTimeout(r, 200)), { stopReason: "end_turn", text: "S" });
    const results = await Promise.all(
      [0, 1, 2, 3, 4].map((i) => code(summarizeCore({ db, claude: slow, now: () => NOW }, "u1", req({ text: `Doc ${i}. `.repeat(60) })))),
    );
    expect(results.filter((r) => r === "ok")).toHaveLength(3);
    expect(results.filter((r) => r === "resource-exhausted")).toHaveLength(2);
    expect(await usage("u1")).toBe(3);
  });

  it("claudeFailureRefundsQuota", async () => {
    const boom: ClaudeCall = async () => { throw new HttpsError("unavailable", "busy"); };
    expect(await code(summarizeCore({ db, claude: boom, now: () => NOW }, "u1", req()))).toBe("unavailable");
    expect(await usage("u1")).toBe(0);
  });
});
