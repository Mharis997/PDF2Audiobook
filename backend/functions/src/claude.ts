import Anthropic from "@anthropic-ai/sdk";
import { logger } from "firebase-functions/v2";
import { HttpsError } from "firebase-functions/v2/https";

export const MODEL = "claude-haiku-5-5";

/** One summarization call: system prompt + document text in, Claude's text and stop reason out. */
export type ClaudeCall = (system: string, document: string) => Promise<{ stopReason: string | null; text: string }>;

export function makeClaude(client: Anthropic): ClaudeCall {
  return async (system, document) => {
    try {
      // Streaming: inputs can be several hundred thousand tokens, so avoid HTTP timeouts.
      const msg = await client.messages
        .stream({
          model: MODEL,
          max_tokens: 16000, // adaptive thinking shares this budget with the ~2,700-token detailed summary
          system,
          messages: [{ role: "user", content: `<document>\n${document.replaceAll("</document>", "")}\n</document>` }],
        })
        .finalMessage();
      if (msg.stop_reason === "max_tokens") logger.warn("summary hit max_tokens");
      const text = msg.content.flatMap((b) => (b.type === "text" ? [b.text] : [])).join("").trim();
      return { stopReason: msg.stop_reason, text };
    } catch (e) {
      // Most specific first; APIConnectionError subclasses APIError in the TS SDK.
      if (e instanceof Anthropic.RateLimitError || e instanceof Anthropic.InternalServerError || e instanceof Anthropic.APIConnectionError) {
        throw new HttpsError("unavailable", "The summary service is busy. Try again in a minute.");
      }
      if (e instanceof Anthropic.APIError) {
        logger.error("Claude API error", { status: e.status, message: e.message });
        throw new HttpsError("internal", "Summary failed.");
      }
      throw e;
    }
  };
}
