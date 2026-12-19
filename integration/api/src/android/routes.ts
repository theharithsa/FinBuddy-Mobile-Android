import type { DecodedIdToken } from 'firebase-admin/auth';
import type { Firestore } from 'firebase-admin/firestore';
import { requestData } from '../errors';
import type { Operation } from '../openapi';
import {
  importSmsExpense, importSmsHistory, smsDevice, smsDeviceInput, smsDeviceState,
  smsExpenseInput, smsExpenseResult, smsHistoryInput, smsHistoryResult,
} from './sms';

export const androidOperations: Operation[] = [
  { id: 'android-sms-device', method: 'POST', path: '/android/sms-import/device', tag: 'Android', summary: 'Check, assign or release this installation for a profile', access: 'session', request: smsDeviceInput, response: smsDeviceState },
  { id: 'android-sms-expense', method: 'POST', path: '/android/sms-import/expenses', tag: 'Android', summary: 'Save a parsed expense from the assigned installation', access: 'session', request: smsExpenseInput, response: smsExpenseResult },
  { id: 'android-sms-history', method: 'POST', path: '/android/sms-import/history', tag: 'Android', summary: 'Import earlier payment alerts with per-expense duplicate results', access: 'session', request: smsHistoryInput, response: smsHistoryResult },
];

type Handler = (db: Firestore, session: DecodedIdToken, body: unknown) => Promise<unknown>;
const handlers = {
  'android-sms-device': (db, session, body) => smsDevice(db, session.uid, requestData(smsDeviceInput, body)),
  'android-sms-expense': (db, session, body) => importSmsExpense(db, session, requestData(smsExpenseInput, body)),
  'android-sms-history': (db, session, body) => importSmsHistory(db, session, requestData(smsHistoryInput, body)),
} satisfies Record<string, Handler>;

type AndroidOperationId = keyof typeof handlers;

export function handlesAndroidOperation(id: string): id is AndroidOperationId {
  return Object.hasOwn(handlers, id);
}

export function dispatchAndroidOperation(id: AndroidOperationId, db: Firestore, session: DecodedIdToken, body: unknown) {
  return handlers[id](db, session, body);
}
