import { FieldValue, type Firestore } from "firebase-admin/firestore";

export const FREE_LIMIT = 3;
export const PRO_LIMIT = 100;

const monthKey = (now: Date) => `${now.getUTCFullYear()}${String(now.getUTCMonth() + 1).padStart(2, "0")}`;
const usageDoc = (db: Firestore, uid: string, now: Date) => db.doc(`usage/${uid}_${monthKey(now)}`);

export async function isPro(db: Firestore, uid: string, now: Date): Promise<boolean> {
  const expiry = (await db.doc(`pro/${uid}`).get()).data()?.expiry;
  return typeof expiry === "number" && expiry > now.getTime();
}

export async function canSummarize(db: Firestore, uid: string, pro: boolean, now: Date): Promise<boolean> {
  const count = (await usageDoc(db, uid, now).get()).data()?.count ?? 0;
  return count < (pro ? PRO_LIMIT : FREE_LIMIT);
}

// shortcut: check-then-consume lets parallel requests from one user overshoot by a few; switch to a reservation transaction if abuse shows up.
export async function consume(db: Firestore, uid: string, now: Date): Promise<void> {
  await usageDoc(db, uid, now).set({ count: FieldValue.increment(1) }, { merge: true });
}
