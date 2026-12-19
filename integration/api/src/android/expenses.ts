import type { Firestore, Transaction } from 'firebase-admin/firestore';
import { resource } from '../contracts';
import { ApiError } from '../errors';
import type { FinancialScope } from '../financial-scope';
import { createJournal, ownerCollection, rememberApp } from '../records';
import { digest } from '../tokens';

function smsJournal(db: Firestore, scope: FinancialScope, id: string) {
  return createJournal(db, scope).doc(digest('android-sms\0' + id));
}

function writeSmsExpense(db: Firestore, tx: Transaction, scope: FinancialScope, id: string, expense: Record<string, unknown>, createdAt: string) {
  const contributor = typeof scope === 'string' ? {} : { createdBy: scope.actorName, createdByUid: scope.actor };
  tx.create(ownerCollection(db, scope, resource('expenses').collection).doc(id), { ...expense, createdAt, ...contributor });
  rememberApp(tx, db, scope, 'expenses', expense.app);
}

export async function saveImportedExpense(db: Firestore, tx: Transaction, scope: FinancialScope, id: string, expense: Record<string, unknown>) {
  const record = ownerCollection(db, scope, resource('expenses').collection).doc(id);
  const operation = smsJournal(db, scope, id);
  const [existing, saved] = await tx.getAll(record, operation);
  if (saved.exists) {
    if (!existing.exists) throw new ApiError(409, 'record_removed', 'This SMS expense has already been removed.');
    return;
  }
  const createdAt = new Date().toISOString();
  if (!existing.exists) writeSmsExpense(db, tx, scope, id, expense, createdAt);
  tx.create(operation, { recordId: id, createdAt });
}

type HistoryExpense = { id: string; expense: Record<string, unknown> & { amount: number } };
export const smsHistoryStatuses = ['added', 'same_amount', 'already_imported', 'removed'] as const;
type HistoryStatus = (typeof smsHistoryStatuses)[number];

export async function saveSmsHistory(db: Firestore, tx: Transaction, scope: FinancialScope, entries: HistoryExpense[]) {
  const expenses = ownerCollection(db, scope, resource('expenses').collection);
  const ids = [...new Set(entries.map(({ id }) => id))];
  const docs = await tx.getAll(...ids.flatMap(id => [expenses.doc(id), smsJournal(db, scope, id)]));
  const present = new Set(ids.filter((_, i) => docs[2 * i].exists));
  const journaled = new Set(ids.filter((_, i) => docs[2 * i + 1].exists));
  const amounts = [...new Set(entries.flatMap(({ id, expense }) =>
    present.has(id) || journaled.has(id) ? [] : [Math.round(expense.amount * 100)]))];
  const matches = await Promise.all(amounts.map(paise => tx.get(expenses
    .where('amount', '>=', (paise - 0.5) / 100)
    .where('amount', '<', (paise + 0.5) / 100)
    .select('amount').limit(1))));
  const occupied = new Set(amounts.filter((_, index) => !matches[index].empty));
  const createdAt = new Date().toISOString();
  return entries.map(({ id, expense }): { id: string; status: HistoryStatus } => {
    const amount = Math.round(expense.amount * 100);
    let status: HistoryStatus;
    if (present.has(id)) status = 'already_imported';
    else if (journaled.has(id)) status = 'removed';
    else if (occupied.has(amount)) status = 'same_amount';
    else {
      writeSmsExpense(db, tx, scope, id, expense, createdAt);
      present.add(id);
      occupied.add(amount);
      status = 'added';
    }
    if (present.has(id) && !journaled.has(id)) {
      tx.create(smsJournal(db, scope, id), { recordId: id, createdAt });
      journaled.add(id);
    }
    return { id, status };
  });
}
