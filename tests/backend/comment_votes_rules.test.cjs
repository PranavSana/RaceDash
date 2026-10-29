// Demo-only real rules/query checks; run sequentially with the other destructive emulator suites.
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { createHash } = require('node:crypto');
const { before, after, test } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const {
  doc, collection, collectionGroup, getDoc, getDocs, setDoc, updateDoc, deleteDoc,
  query, where, orderBy, documentId, limit, startAfter, Timestamp, writeBatch,
} = require('firebase/firestore');

const root = resolve(__dirname, '../..');
const projectId = 'demo-racedash-community';
const commentPath = 'communityRaces/vote-race/reviews/vote-review/comments';
const votePath = uid => `communityAccounts/${uid}/commentVotes`;
const voteId = path => createHash('sha256').update(path, 'utf8').digest('hex');
const branches = [['', 'root'], ['root-upvotes', 'reply'], ['reply-upvotes', 'deep']];
const comments = branches.flatMap(([parentId, prefix]) => [
  { id: `${prefix}-upvotes`, upvoteCount: 10, downvoteCount: 9, createdAt: 5000 },
  { id: `${prefix}-score`, upvoteCount: 9, downvoteCount: 0, createdAt: 4000 },
  { id: `${prefix}-tie-a`, upvoteCount: 9, downvoteCount: 1, createdAt: 1000 },
  { id: `${prefix}-tie-b`, upvoteCount: 9, downvoteCount: 1, createdAt: 1000 },
  { id: `${prefix}-time`, upvoteCount: 9, downvoteCount: 1, createdAt: 2000 },
  ...Array.from({ length: 40 }, (_, i) => ({
    id: `${prefix}-row-${String(i).padStart(2, '0')}`,
    upvoteCount: i % 4, downvoteCount: i % 3, createdAt: Math.floor(i / 4) * 1000,
  })),
].map(item => ({ ...item, parentId, voteScore: item.upvoteCount - item.downvoteCount })));
const visibleIds = comments.filter(item => item.parentId === '').slice(0, 37).map(item => item.id);
const voteIds = visibleIds.map(id => voteId(`${commentPath}/${id}`));
const fieldsBySort = {
  Best: [['upvoteCount', 'desc'], ['voteScore', 'desc'], ['createdAt', 'asc']],
  Newest: [['createdAt', 'desc']],
  Oldest: [['createdAt', 'asc']],
};
let env, publicDb, alice, bob;

before(async () => {
  assert.match(process.env.FIRESTORE_EMULATOR_HOST || '', /^(127\.0\.0\.1|localhost):8080$/);
  assert.equal(process.env.GCLOUD_PROJECT, projectId);
  env = await initializeTestEnvironment({ projectId, firestore: {
    host: '127.0.0.1', port: 8080, rules: readFileSync(resolve(root, 'firestore.rules'), 'utf8'),
  } });
  await env.clearFirestore();
  publicDb = env.unauthenticatedContext().firestore();
  alice = env.authenticatedContext('alice').firestore();
  bob = env.authenticatedContext('bob').firestore();
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const batch = writeBatch(db);
    batch.set(doc(db, 'communityRaces/vote-race'), { completed: true });
    batch.set(doc(db, 'communityRaces/upcoming-vote-race'), { completed: false });
    batch.set(doc(db, 'communityAccounts/alice'), { termsVersion: 'private' });
    batch.set(doc(db, 'communityAccounts/bob'), { termsVersion: 'private' });
    for (const item of comments) {
      const { id, ...data } = item;
      batch.set(doc(db, `${commentPath}/${id}`), {
        ...data, createdAt: Timestamp.fromMillis(data.createdAt), authorUid: 'alice', text: id,
      });
    }
    batch.set(doc(db, 'communityRaces/upcoming-vote-race/reviews/review/comments/comment'), {
      parentId: '', upvoteCount: 0, downvoteCount: 0, voteScore: 0, createdAt: Timestamp.now(),
    });
    for (const [i, id] of visibleIds.entries()) {
      const data = { commentPath: `${commentPath}/${id}`, raceId: 'vote-race',
        reviewId: 'vote-review', commentId: id, vote: 'UP', updatedAt: Timestamp.now() };
      batch.set(doc(db, `${votePath('alice')}/${voteIds[i]}`), data);
      if (i < 2) batch.set(doc(db, `${votePath('bob')}/${voteIds[i]}`), { ...data, vote: 'DOWN' });
    }
    await batch.commit();
  });
});
after(async () => { if (env) await env.cleanup(); });

async function pages(db, path, constraints) {
  let cursor;
  const ids = [], sizes = [];
  for (let page = 0; page < 10; page++) {
    const snapshot = await getDocs(query(collection(db, path), ...constraints,
      ...(cursor ? [startAfter(cursor)] : []), limit(20)));
    ids.push(...snapshot.docs.map(item => item.id));
    sizes.push(snapshot.size);
    if (snapshot.size < 20) return { ids, sizes };
    cursor = snapshot.docs.at(-1);
  }
  throw Error('Pagination did not terminate');
}
function compare(fields) {
  return (a, b) => {
    for (const [field, direction] of [...fields, ['id', 'asc']]) {
      const result = a[field] < b[field] ? -1 : a[field] > b[field] ? 1 : 0;
      if (result) return direction === 'asc' ? result : -result;
    }
    return 0;
  };
}

test('exact sibling composites cover Best, Newest and existing Oldest; private document-ID queries need none', () => {
  // Firestore's emulator accepts missing composites; declaration checks cover that gap, not build status.
  const config = JSON.parse(readFileSync(resolve(root, 'firestore.indexes.json'), 'utf8'));
  const actual = config.indexes.filter(index => index.collectionGroup === 'comments');
  const expected = Object.values(fieldsBySort).map(fields => ({
    collectionGroup: 'comments', queryScope: 'COLLECTION', fields: [
      { fieldPath: 'parentId', order: 'ASCENDING' },
      ...fields.map(([fieldPath, direction]) => ({ fieldPath, order: direction === 'asc' ? 'ASCENDING' : 'DESCENDING' })),
      { fieldPath: '__name__', order: 'ASCENDING' },
    ],
  }));
  assert.deepEqual(actual.toSorted((a, b) => JSON.stringify(a).localeCompare(JSON.stringify(b))),
    expected.toSorted((a, b) => JSON.stringify(a).localeCompare(JSON.stringify(b))));
  assert.equal(config.indexes.some(index => index.collectionGroup === 'commentVotes'), false);
});
for (const [parentId, prefix] of branches) {
  for (const [sort, fields] of Object.entries(fieldsBySort)) {
    test(`${sort} parent=${parentId || 'root'}: 20-row cursors preserve sibling boundaries and ties`, async () => {
      const constraints = [where('parentId', '==', parentId),
        ...fields.map(([field, direction]) => orderBy(field, direction)), orderBy(documentId(), 'asc')];
      const result = await pages(publicDb, commentPath, constraints);
      const expected = comments.filter(item => item.parentId === parentId).toSorted(compare(fields)).map(item => item.id);
      assert.deepEqual(result.sizes, [20, 20, 5]);
      assert.deepEqual(result.ids, expected);
      assert.equal(new Set(result.ids).size, 45);
      if (sort === 'Best') assert.deepEqual(result.ids.slice(0, 5),
        ['upvotes', 'score', 'tie-a', 'tie-b', 'time'].map(suffix => `${prefix}-${suffix}`));
    });
  }
}
for (const [name, db] of [['owner', () => alice], ['other-user', () => bob], ['anonymous', () => publicDb]]) {
  const check = name === 'owner' ? assertSucceeds : assertFails;
  test(`${name} private vote get and missing-document probe`, async () => {
    await check(getDoc(doc(db(), `${votePath('alice')}/${voteIds[0]}`)));
    await check(getDoc(doc(db(), `${votePath('alice')}/${'0'.repeat(64)}`)));
  });
  test(`${name} private vote collection enumeration`, async () => {
    const snapshot = await check(getDocs(collection(db(), votePath('alice'))));
    if (name === 'owner') assert.equal(snapshot.size, 37);
  });
  test(`${name} private visible-vote document-ID queries in chunks of at most 30`, async () => {
    const found = [];
    for (let start = 0; start < voteIds.length; start += 30) {
      const snapshot = await check(getDocs(query(collection(db(), votePath('alice')),
        where(documentId(), 'in', voteIds.slice(start, start + 30)))));
      if (name === 'owner') found.push(...snapshot.docs.map(item => item.id));
    }
    if (name === 'owner') assert.deepEqual(found.toSorted(), voteIds.toSorted());
  });
  test(`${name} cannot enumerate voter identities through collection-group queries`, async () => {
    await assertFails(getDocs(collectionGroup(db(), 'commentVotes')));
    await assertFails(getDocs(query(collectionGroup(db(), 'commentVotes'),
      where('commentPath', '==', `${commentPath}/${visibleIds[0]}`))));
  });
  test(`${name} cannot forge, change or delete votes, even when accompanied by a counter write`, async () => {
    const vote = doc(db(), `${votePath('alice')}/${voteIds[0]}`);
    const forged = { commentPath: `${commentPath}/forged`, raceId: 'vote-race', reviewId: 'vote-review',
      commentId: 'forged', vote: 'UP', updatedAt: Timestamp.now() };
    await assertFails(setDoc(doc(db(), `${votePath('alice')}/${voteId(forged.commentPath)}`), forged));
    await assertFails(setDoc(vote, forged));
    await assertFails(updateDoc(vote, { vote: 'DOWN', extraData: 'forged' }));
    await assertFails(deleteDoc(vote));
    const batch = writeBatch(db());
    batch.update(doc(db(), `${commentPath}/${visibleIds[0]}`), { upvoteCount: 11, voteScore: 2 });
    batch.update(vote, { vote: 'UP' });
    await assertFails(batch.commit());
  });
  test(`${name} cannot create, mutate or delete comments or trusted aggregates`, async () => {
    const comment = doc(db(), `${commentPath}/${visibleIds[0]}`);
    await assertFails(setDoc(doc(db(), `${commentPath}/forged`), {
      parentId: '', authorUid: 'alice', text: 'forged', upvoteCount: 999, downvoteCount: 0,
      voteScore: 999, createdAt: Timestamp.now(),
    }));
    for (const mutation of [
      { upvoteCount: 999 }, { downvoteCount: -1 }, { voteScore: 999 }, { voteRevision: 999 }, { text: 'changed' },
      { authorUid: 'bob' }, { parentId: 'reply-upvotes' }, { createdAt: Timestamp.now() },
      { extraData: 'schema pollution' },
    ]) await assertFails(updateDoc(comment, mutation));
    await assertFails(deleteDoc(comment));
  });
}
test('private owner scoping also permits Bob to query only his votes', async () => {
  const snapshot = await assertSucceeds(getDocs(query(collection(bob, votePath('bob')),
    where(documentId(), 'in', voteIds.slice(0, 30)))));
  assert.equal(snapshot.size, 2);
  assert(snapshot.docs.every(item => item.data().vote === 'DOWN'));
  await assertFails(getDocs(collection(alice, votePath('bob'))));
  await assertFails(getDocs(collection(alice, 'communityAccounts')));
});
for (const [sort, fields] of Object.entries(fieldsBySort)) {
  test(`${sort} cannot expose comments on an upcoming race`, async () => {
    await assertFails(getDocs(query(collection(publicDb,
      'communityRaces/upcoming-vote-race/reviews/review/comments'), where('parentId', '==', ''),
    ...fields.map(([field, direction]) => orderBy(field, direction)), orderBy(documentId(), 'asc'), limit(20))));
  });
}
