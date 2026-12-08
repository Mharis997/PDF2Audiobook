import { createHash } from "node:crypto";
import type { Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";

export const PRODUCT_ID = "pro_monthly";
const ACTIVE = new Set(["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD"]);

/** The fields we use from Play Developer API purchases.subscriptionsv2.get. */
export interface PlaySubscription {
  subscriptionState?: string | null;
  lineItems?: { productId?: string | null; expiryTime?: string | null }[] | null;
}

export interface PurchaseDeps {
  db: Firestore;
  getSubscription: (packageName: string, token: string) => Promise<PlaySubscription>;
  packageName: string;
  now?: () => Date;
}

/**
 * Verifies a Play subscription server-side. A token grants Pro to one user at a time: verifying it from a new
 * install (new anonymous id) moves Pro there and removes it from the old id, so reinstalls keep Pro but one
 * purchase can't unlock many accounts.
 */
export async function verifyPurchaseCore(deps: PurchaseDeps, uid: string | undefined, data: unknown): Promise<{ pro: boolean; expiry: number }> {
  if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
  const { purchaseToken, productId } = (data ?? {}) as Record<string, unknown>;
  if (typeof purchaseToken !== "string" || !purchaseToken || purchaseToken.length > 4096) throw new HttpsError("invalid-argument", "Bad purchase token.");
  if (productId !== PRODUCT_ID) throw new HttpsError("invalid-argument", "Unknown product.");

  const sub = await deps.getSubscription(deps.packageName, purchaseToken);
  const expiry = Math.max(0, ...(sub.lineItems ?? []).filter((l) => l.productId === PRODUCT_ID).map((l) => Date.parse(l.expiryTime ?? "") || 0));
  const now = (deps.now ?? (() => new Date()))().getTime();
  const pro = ACTIVE.has(sub.subscriptionState ?? "") && expiry > now;

  const tokenHash = createHash("sha256").update(purchaseToken).digest("hex");
  await deps.db.runTransaction(async (tx) => {
    const tokenRef = deps.db.doc(`purchaseTokens/${tokenHash}`);
    const owner = (await tx.get(tokenRef)).data()?.uid;
    if (!pro) return;
    if (owner && owner !== uid) tx.delete(deps.db.doc(`pro/${owner}`));
    tx.set(tokenRef, { uid });
    tx.set(deps.db.doc(`pro/${uid}`), { expiry, tokenHash });
  });
  return { pro, expiry };
}
