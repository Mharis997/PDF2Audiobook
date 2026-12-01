/** Rough token count: ~4 chars per token for alphabetic scripts, 1 per CJK char. Must match Android TokenEstimate.kt. */
const CJK = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]/u;

export function estimateTokens(text: string): number {
  let cjk = 0;
  let other = 0;
  for (const ch of text) CJK.test(ch) ? cjk++ : other++;
  return Math.ceil(other / 4) + cjk;
}

export const SINGLE_MAX = 400_000;
export const CHUNK_MAX = 300_000;
export const HARD_MAX = 1_000_000;

export type Plan = { kind: "single" } | { kind: "mapReduce"; chunks: string[] } | { kind: "tooLong" };

/** One request up to 400K tokens; 400K–1M split on paragraph boundaries into ≤300K chunks; over 1M rejected. */
export function planRequest(text: string): Plan {
  const total = estimateTokens(text);
  if (total > HARD_MAX) return { kind: "tooLong" };
  if (total <= SINGLE_MAX) return { kind: "single" };

  const chunks: string[] = [];
  let cur: string[] = [];
  let curTokens = 0;
  const flush = () => {
    if (cur.length) chunks.push(cur.join("\n\n"));
    cur = [];
    curTokens = 0;
  };
  for (const para of text.split("\n\n")) {
    const t = estimateTokens(para);
    if (t > CHUNK_MAX) {
      flush();
      chunks.push(...splitOversized(para));
      continue;
    }
    if (cur.length && curTokens + t + 1 > CHUNK_MAX) flush(); // +1: the "\n\n" joiner adds at most one token
    cur.push(para);
    curTokens += t + (cur.length > 1 ? 1 : 0);
  }
  flush();
  return { kind: "mapReduce", chunks };
}

// A single paragraph over the limit: cut at the last whitespace before the token budget runs out.
function splitOversized(text: string): string[] {
  const out: string[] = [];
  const chars = Array.from(text);
  let start = 0;
  while (start < chars.length) {
    let cjk = 0;
    let other = 0;
    let end = start;
    let lastSpace = -1;
    while (end < chars.length) {
      CJK.test(chars[end]) ? cjk++ : other++;
      if (Math.ceil(other / 4) + cjk > CHUNK_MAX) break;
      if (/\s/.test(chars[end])) lastSpace = end;
      end++;
    }
    const cut = end < chars.length && lastSpace > start ? lastSpace + 1 : end;
    out.push(chars.slice(start, cut).join(""));
    start = cut;
  }
  return out;
}
