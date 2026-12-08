// Real Firestore rules, using only the local demo project.
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { before, after, test } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const { collection, doc, getDoc, getDocs, setDoc, updateDoc, deleteDoc, serverTimestamp, Timestamp } = require('firebase/firestore');

const projectId = 'demo-racedash-community';
const race = '2024-01-gp';
const otherRace = '2024-02-gp';
const id = 'a1234567890123456789';
const entry = 'communityAccounts/tracker/viewings/' + id;
const queue = 'communityAccounts/tracker/watchLater/' + race;
let env, alice, bob, signedOut;

function viewing(overrides = {}) {
  return { raceId: race, watchedOn: '2024-02-29', mode: null, note: '', createdAt: serverTimestamp(), updatedAt: serverTimestamp(), ...overrides };
}
async function seed(path, value) {
  await env.withSecurityRulesDisabled(async context => setDoc(doc(context.firestore(), path), value));
}
before(async () => {
  assert.match(process.env.FIRESTORE_EMULATOR_HOST || '', /^127\.0\.0\.1:/);
  assert.equal(process.env.GCLOUD_PROJECT, projectId);
  env = await initializeTestEnvironment({ projectId, firestore: { host: '127.0.0.1', port: 8080,
    rules: readFileSync(resolve(__dirname, '../../firestore.rules'), 'utf8') } });
  await env.clearFirestore();
  alice = env.authenticatedContext('tracker').firestore();
  bob = env.authenticatedContext('another').firestore();
  signedOut = env.unauthenticatedContext().firestore();
  await seed('communityAccounts/tracker', { createdAt: Timestamp.now() });
  for (const [raceId, props] of [[race, {}], [otherRace, {}], ['2024-03-gp', { completed: false }],
    ['2024-04-gp', { sessionKind: 'sprint' }], ['2024-05-gp', { raceId: race }]]) {
    await seed('communityRaces/' + raceId, { completed: true, sessionKind: 'gp', raceId, raceDateOnly: '2024-02-28', ...props });
  }
});
after(async () => { if (env) await env.cleanup(); });

test('initialized owner without a public profile or consent may create, repeat, edit and delete a viewing', async () => {
  await assertSucceeds(setDoc(doc(alice, entry), viewing()));
  const repeat = doc(alice, 'communityAccounts/tracker/viewings/b1234567890123456789');
  await assertSucceeds(setDoc(repeat, viewing({ mode: 'replay', note: 'a'.repeat(1000) })));
  assert.equal((await assertSucceeds(getDocs(collection(alice, 'communityAccounts/tracker/viewings')))).size, 2);
  const created = (await getDoc(doc(alice, entry))).data().createdAt;
  await assertSucceeds(updateDoc(doc(alice, entry), { note: 'private', updatedAt: serverTimestamp() }));
  assert((await getDoc(doc(alice, entry))).data().createdAt.isEqual(created));
  await assertFails(updateDoc(doc(alice, entry), { raceId: otherRace, updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(doc(alice, entry), { createdAt: Timestamp.fromMillis(0), updatedAt: serverTimestamp() }));
  await assertSucceeds(deleteDoc(repeat));
});

test('queue has one entry per race, with only a server timestamp', async () => {
  await assertSucceeds(setDoc(doc(alice, queue), { addedAt: serverTimestamp() }));
  await assertSucceeds(setDoc(doc(alice, queue), { addedAt: serverTimestamp() }));
  assert.equal((await getDocs(collection(alice, 'communityAccounts/tracker/watchLater'))).size, 1);
  await assertFails(updateDoc(doc(alice, queue), { note: 'private', addedAt: serverTimestamp() }));
  await assertFails(setDoc(doc(alice, queue), { addedAt: Timestamp.fromMillis(0) }));
});

test('wrong UID and anonymous clients cannot get, list, edit or delete either tracking collection', async () => {
  for (const client of [bob, signedOut]) {
    await assertFails(getDoc(doc(client, entry)));
    await assertFails(getDoc(doc(client, queue)));
    for (const name of ['viewings', 'watchLater']) await assertFails(getDocs(collection(client, 'communityAccounts/tracker/' + name)));
    await assertFails(updateDoc(doc(client, entry), { note: 'edited', updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(client, queue), { addedAt: serverTimestamp() }));
    await assertFails(deleteDoc(doc(client, entry)));
    await assertFails(deleteDoc(doc(client, queue)));
  }
});

test('tracking rejects malformed calendar days, invalid notes and public or extra fields', async () => {
  for (const bad of [
    { watchedOn: '2024-02-26' }, { watchedOn: '2025-02-29' }, { watchedOn: '2024-04-31' },
    { watchedOn: '2024-2-29' }, { watchedOn: '9999-12-31' }, { watchedOn: 20240229 },
    { mode: 'drive' }, { mode: [] }, { note: {} }, { note: 'a'.repeat(1001) },
    { private: false }, { rating: 5 }, { createdAt: Timestamp.fromMillis(0) }, { updatedAt: Timestamp.fromMillis(0) },
  ]) {
    await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/viewings/c1234567890123456789'), viewing(bad)));
  }
  await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/viewings/invalid'), viewing()));
  const missing = viewing();
  delete missing.note;
  await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/viewings/c1234567890123456789'), missing));
});

test('viewings accept the day before the canonical date and bound live and attended modes', async () => {
  const ref = doc(alice, 'communityAccounts/tracker/viewings/d1234567890123456789');
  for (const watchedOn of ['2024-02-27', '2024-02-28', '2024-02-29']) {
    for (const mode of [null, 'live', 'attended', 'replay', 'highlights']) {
      await assertSucceeds(setDoc(ref, viewing({ watchedOn, mode })));
      await assertSucceeds(deleteDoc(ref));
    }
  }
  for (const mode of ['live', 'attended']) {
    await assertFails(setDoc(ref, viewing({ watchedOn: '2024-02-26', mode })));
    await assertFails(setDoc(ref, viewing({ watchedOn: '2024-03-01', mode })));
    await assertSucceeds(setDoc(ref, viewing({ watchedOn: '2024-03-01', mode: 'replay' })));
    await assertFails(updateDoc(ref, { mode, updatedAt: serverTimestamp() }));
    await assertSucceeds(deleteDoc(ref));
  }
});

test('legacy out-of-window modes allow note edits but cannot be assigned to another date', async () => {
  const path = 'communityAccounts/tracker/viewings/e1234567890123456789';
  await seed(path, { ...viewing({ watchedOn: '2025-02-28', mode: 'live' }), createdAt: Timestamp.now(), updatedAt: Timestamp.now() });
  const ref = doc(alice, path);
  await assertSucceeds(updateDoc(ref, { note: 'A private correction', updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref, { watchedOn: '2025-03-01', updatedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref, { mode: 'attended', updatedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(ref, { mode: 'replay', updatedAt: serverTimestamp() }));
});

test('only canonical completed Grands Prix are eligible for either collection', async () => {
  for (const raceId of ['2024-1-gp', '2024-03-gp', '2024-04-gp', '2024-05-gp', '2024-06-gp']) {
    await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/viewings/c1234567890123456789'), viewing({ raceId })));
    await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/watchLater/' + raceId), { addedAt: serverTimestamp() }));
  }
});

test('deletion jobs lock private reads and writes, including pending updates and new rows', async () => {
  await seed('communityDeletionJobs/tracker', { phase: 'viewings' });
  await assertFails(getDoc(doc(alice, entry)));
  await assertFails(getDocs(collection(alice, 'communityAccounts/tracker/watchLater')));
  await assertFails(updateDoc(doc(alice, entry), { note: 'late device sync', updatedAt: serverTimestamp() }));
  await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/watchLater/' + otherRace), { addedAt: serverTimestamp() }));
  await assertFails(deleteDoc(doc(alice, queue)));
});

test('a stale auth identity cannot recreate private viewing or queue documents after erasure', async () => {
  await env.withSecurityRulesDisabled(async context => {
    const admin = context.firestore();
    await deleteDoc(doc(admin, 'communityAccounts/tracker'));
    await deleteDoc(doc(admin, 'communityDeletionJobs/tracker'));
  });
  await assertFails(setDoc(doc(alice, 'communityAccounts/tracker'), { createdAt: serverTimestamp() }));
  await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/viewings/c1234567890123456789'), viewing()));
  await assertFails(setDoc(doc(alice, 'communityAccounts/tracker/watchLater/' + otherRace), { addedAt: serverTimestamp() }));
});
