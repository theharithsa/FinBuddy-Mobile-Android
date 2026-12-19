import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { account, api, db, firestoreHost, mint, project } from '../emulator-fixture';

const expense = { amount: 125.99, category: 'Food & Dining', description: 'Synthetic expense', date: '2026-01-12' };

test('Android SMS locks a profile to one phone and routes expenses to its assigned ledger', async () => {
  const [owner, editor] = await Promise.all([account(undefined, true), account(undefined, true)]);
  const business = randomUUID();
  const route = '/profiles/' + business;
  const phones = [randomUUID(), randomUUID()];
  const devicePath = '/android/sms-import/device';
  const expensePath = '/android/sms-import/expenses';
  type Action = 'status' | 'assign' | 'release';
  const device = (action: Action, profileId: string | null, installationId: string, token = owner.idToken) =>
    api(devicePath, token, 'POST', { action, profileId, installationId });
  const fingerprint = randomUUID().replaceAll('-', '').repeat(2);
  const add = (profileId: string | null, installationId: string, token = owner.idToken) =>
    api(expensePath, token, 'POST', { profileId, installationId, fingerprint, expense });
  const status = async (response: Response, expected: number) => {
    const data = await response.json() as Record<string, unknown>;
    assert.equal(response.status, expected, JSON.stringify(data));
    return data;
  };

  await status(await api('/profiles', owner.idToken, 'POST', {
    id: business, name: 'Emulator business', kind: 'Business', color: 'ocean',
  }), 201);
  const invitation = await status(await api(route + '/invitations', owner.idToken, 'POST', {
    email: editor.email, role: 'editor', tools: ['expenses'],
  }), 201);
  await status(await api('/profiles/invitations/' + invitation.id + '/accept', editor.idToken, 'POST'), 200);

  const answers = await Promise.all(phones.map((phone) => device('assign', null, phone)));
  assert.deepEqual(answers.map((result) => result.status).sort(), [200, 409]);
  const personalPhone = phones[answers.findIndex((result) => result.status === 200)];
  const businessPhone = phones.find((phone) => phone !== personalPhone)!;
  assert.equal((await status(await device('status', null, businessPhone), 200)).state, 'on_another_device');
  await status(await device('assign', business, businessPhone), 200);
  await status(await device('assign', business, personalPhone), 409);
  await status(await device('assign', business, randomUUID(), editor.idToken), 409);
  await status(await device('release', business, personalPhone), 200);
  assert.equal((await status(await device('status', business, businessPhone), 200)).state, 'on_this_device');

  const id = 'android-sms-' + fingerprint;
  assert.equal((await status(await add(null, personalPhone), 200)).id, id);
  assert.equal((await status(await add(business, businessPhone), 200)).id, id);
  const refused = await status(await add(business, personalPhone), 409);
  assert.deepEqual(refused.error && (refused.error as {code: string}).code, 'sms_device_required');
  assert.equal((await add(null, randomUUID(), (await mint(owner.idToken, 'read-write')).token)).status, 401);
  await status(await api(expensePath, owner.idToken, 'POST', {
    profileId: business, installationId: businessPhone, fingerprint, expense: { ...expense, body: 'Synthetic text' },
  }), 400);
  const assignment = `http://${firestoreHost}/v1/projects/${project}/databases/(default)/documents/prod/data/androidSmsProfiles/profile:${business}`;
  const headers = { Authorization: `Bearer ${owner.idToken}` };
  assert.equal((await fetch(assignment, { headers })).status, 403);
  assert.equal((await fetch(assignment, {
    method: 'PATCH', headers: { ...headers, 'Content-Type': 'application/json' },
    body: JSON.stringify({ fields: { device: { stringValue: 'denied' } } }),
  })).status, 403);
  const personalRecord = db.doc(`prod/data/users/${owner.localId}/expenses/${id}`);
  const businessRecord = db.doc(`prod/data/profiles/${business}/expenses/${id}`);
  assert.equal((await personalRecord.get()).get('amount'), expense.amount);
  assert.equal((await businessRecord.get()).get('createdByUid'), owner.localId);
  await status(await api(route + '/expenses/' + id, editor.idToken, 'PATCH', { description: 'Edited business expense' }), 200);
  await status(await add(business, businessPhone), 200);
  assert.equal((await businessRecord.get()).get('description'), 'Edited business expense');
  assert.equal((await personalRecord.get()).get('description'), expense.description);
  await personalRecord.delete();
  await status(await add(null, personalPhone), 409);
  assert.equal((await personalRecord.get()).exists, false);

  await status(await device('release', business, businessPhone), 200);
  await status(await add(business, businessPhone), 409);
  const editorPhone = randomUUID();
  await status(await device('assign', business, editorPhone, editor.idToken), 200);
  assert.equal((await api(route + '/members/' + editor.localId, owner.idToken, 'PATCH', {
    role: 'viewer', tools: ['expenses'],
  })).status, 204);
  await status(await add(business, editorPhone, editor.idToken), 403);
  await status(await device('assign', business, personalPhone), 200);
  assert.equal((await status(await device('status', null, businessPhone), 200)).state, 'available');
});

test('Android inbox import skips the same amount within a profile and records each result', async () => {
  const [owner, viewer] = await Promise.all([account(undefined, true), account(undefined, true)]);
  const business = randomUUID();
  const root = '/profiles/' + business;
  const basePath = '/android/sms-import/history';
  const phone = randomUUID();
  const otherPhone = randomUUID();
  const item = (amount: number) => ({
    fingerprint: randomUUID().replaceAll('-', '').repeat(2),
    expense: { ...expense, amount },
  });
  const add = (profileId: string | null, amounts: ReturnType<typeof item>[], installationId = phone, token = owner.idToken) =>
    api(basePath, token, 'POST', { profileId, installationId, expenses: amounts });
  const result = async (reply: Response) => {
    const data = await reply.json() as { results: { id: string; status: string }[] };
    assert.equal(reply.status, 200, JSON.stringify(data));
    return data.results;
  };
  assert.equal((await api('/profiles', owner.idToken, 'POST', {
    id: business, name: 'History business', kind: 'Business', color: 'ocean',
  })).status, 201);
  const businessLedger = db.collection(`prod/data/profiles/${business}/expenses`);
  const personalLedger = db.collection(`prod/data/users/${owner.localId}/expenses`);
  await businessLedger.doc('earlier-manual').set({ ...expense, amount: 80.1, date: '2024-01-09' });
  await personalLedger.doc('separate-ledger').set({ ...expense, amount: 399.25 });

  const first = item(499);
  const outcome = await result(await add(business, [first, item(80.1), item(399.25), item(499), first, item(80.11)]));
  assert.deepEqual(outcome.map(row => row.status), ['added', 'same_amount', 'added', 'same_amount', 'already_imported', 'added']);
  assert.equal((await businessLedger.get()).size, 4);
  assert.equal((await personalLedger.get()).size, 1);
  assert.deepEqual((await result(await add(null, [item(399.25)]))).map(row => row.status), ['same_amount']);

  // A replay keeps the existing expense and a removed expense stays removed.
  const firstRecord = businessLedger.doc(outcome[0].id);
  await firstRecord.update({ description: 'Edited after import' });
  assert.equal((await result(await add(business, [first])))[0].status, 'already_imported');
  assert.equal((await firstRecord.get()).get('description'), 'Edited after import');
  await firstRecord.delete();
  assert.equal((await result(await add(business, [first])))[0].status, 'removed');

  // Two one-time imports may race while automatic import is unassigned.
  const concurrent = await Promise.all([add(business, [item(63.54)]), add(business, [item(63.54)], otherPhone)]);
  assert.deepEqual((await Promise.all(concurrent.map(result))).map(rows => rows[0].status).sort(), ['added', 'same_amount']);
  const assign = await api('/android/sms-import/device', owner.idToken, 'POST', {
    action: 'assign', installationId: phone, profileId: business,
  });
  assert.equal(assign.status, 200);
  const conflict = await add(business, [item(271.29)], otherPhone);
  assert.equal(conflict.status, 409);
  assert.equal((await conflict.json() as { error: { code: string } }).error.code, 'sms_device_conflict');
  assert.equal((await result(await add(business, [item(271.29)])))[0].status, 'added');
  const invite = await api(root + '/invitations', owner.idToken, 'POST', {
    email: viewer.email, role: 'viewer', tools: ['expenses'],
  });
  assert.equal(invite.status, 201);
  const invitation = await invite.json() as { id: string };
  assert.equal((await api('/profiles/invitations/' + invitation.id + '/accept', viewer.idToken, 'POST')).status, 200);
  assert.equal((await add(business, [item(211.07)], otherPhone, viewer.idToken)).status, 403);
  assert.equal((await add(null, [item(211.07)], otherPhone, (await mint(owner.idToken, 'read-write')).token)).status, 401);
  const forbiddenText = item(234.56);
  assert.equal((await api(basePath, owner.idToken, 'POST', {
    profileId: business, installationId: phone,
    expenses: [{ ...forbiddenText, expense: { ...forbiddenText.expense, body: 'synthetic SMS text' } }],
  })).status, 400);
});
