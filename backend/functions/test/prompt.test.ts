import { describe, expect, it } from "vitest";
import { buildSystemPrompt, languageName, WORDS } from "../src/prompt.js";

describe("buildSystemPrompt", () => {
  it("promptHasWordTargetAndLanguage", () => {
    const p = buildSystemPrompt("detailed", "hi");
    expect(p).toContain("2000");
    expect(p).toContain("Hindi");
  });

  it("word targets match the spec", () => expect(WORDS).toEqual({ short: 300, medium: 750, detailed: 2000 }));

  it("asks for plain spoken prose", () => {
    const p = buildSystemPrompt("short", "en").toLowerCase();
    for (const s of ["markdown", "bullet", "table"]) expect(p).toContain(s);
  });

  it("treats the document as data", () => expect(buildSystemPrompt("medium", "fr")).toContain("<document>"));

  it("knows all eight app languages", () => {
    for (const tag of ["en", "es", "fr", "hi", "it", "ja", "pt", "zh"]) expect(languageName(tag)).toBeTruthy();
    expect(languageName("de")).toBeUndefined();
  });
});
