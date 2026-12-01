import { describe, expect, it } from "vitest";
import { CHUNK_MAX, estimateTokens, planRequest } from "../src/tokens.js";

describe("estimateTokens (same vectors as Android TokenEstimateTest)", () => {
  it.each([
    ["abcd", 1],
    ["abcde", 2],
    ["你好", 2],
    ["ひらカ", 3],
    ["abcd你好", 3],
    ["", 0],
  ])("%s -> %i", (text, tokens) => expect(estimateTokens(text)).toBe(tokens));
});

describe("planRequest", () => {
  const para = (tokens: number) => "word ".repeat(Math.ceil((tokens * 4) / 5)).trim();

  it("planSingle", () => expect(planRequest(para(1000))).toEqual({ kind: "single" }));

  it("planMapReduceChunksUnder300k", () => {
    const text = Array.from({ length: 6 }, () => para(100_000)).join("\n\n"); // ~600K tokens
    const plan = planRequest(text);
    expect(plan.kind).toBe("mapReduce");
    if (plan.kind !== "mapReduce") return;
    expect(plan.chunks.length).toBeGreaterThanOrEqual(2);
    for (const c of plan.chunks) expect(estimateTokens(c)).toBeLessThanOrEqual(CHUNK_MAX);
    expect(plan.chunks.join("\n\n")).toBe(text);
  });

  it("planSplitsOversizedParagraph", () => {
    const plan = planRequest(para(500_000)); // one paragraph, no blank lines
    expect(plan.kind).toBe("mapReduce");
    if (plan.kind === "mapReduce") for (const c of plan.chunks) expect(estimateTokens(c)).toBeLessThanOrEqual(CHUNK_MAX);
  });

  it("planTooLong", () => expect(planRequest(para(1_100_000))).toEqual({ kind: "tooLong" }));
});
