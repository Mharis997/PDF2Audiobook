import { FieldValue, type Firestore } from "firebase-admin/firestore";

export const FREE_LIMIT = 3;
export const PRO_LIMIT = 100;

const monthKey = (now: Date) => `${now.getUTCFullYear()}${String(now.getUTCMonth() + 1).padStart(2, "0")}`;
const usageDoc = (db: Firestore, uid: string, now: Date) => db.doc(`usage/${uid}_${monthKey(now)}`);

export async function isPro(db: Firestore, uid: string, now: Date): Promise<boolean> {
  const expiry = (await db.doc(`pro/${uid}`).get()).data()?.expiry;
  return typeof expiry === "number" && expiry > now.getTime();
}

/** Takes one unit of this month's quota up front, atomically, so parallel requests can't overshoot. */
export async function reserve(db: Firestore, uid: string, pro: boolean, now: Date): Promise<boolean> {
  const ref = usageDoc(db, uid, now);
  return db.runTransaction(async (tx) => {
    const count = (await tx.get(ref)).data()?.count ?? 0;
    if (count >= (pro ? PRO_LIMIT : FREE_LIMIT)) return false;
    tx.set(ref, { count: count + 1 }, { merge: true });
    return true;
  });
}

/** Gives the unit back when the summary failed. */
export async function refund(db: Firestore, uid: string, now: Date): Promise<void> {
  await usageDoc(db, uid, now).set({ count: FieldValue.increment(-1) }, { merge: true });
}
