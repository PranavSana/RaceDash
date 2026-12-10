// Real Firestore rules and query tests. NODE_PATH may point at isolated test dependencies.
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { before, after, test } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertSucceeds, assertFails } = require('@firebase/rules-unit-testing');
const { doc, getDoc, setDoc, collection, collectionGroup, query, where, orderBy, documentId, limit, startAfter, getDocs, Timestamp } = require('firebase/firestore');
const root = resolve(__dirname, '../..');
const projectId = 'demo-racedash-community';
let env, publicDb, alice, bob;
const races = [];
before(async () => {
  assert.match(process.env.FIRESTORE_EMULATOR_HOST || '', /^(127\.0\.0\.1|localhost):/);
  assert.equal(process.env.GCLOUD_PROJECT, projectId);
  env = await initializeTestEnvironment({projectId, firestore:{host:'127.0.0.1',port:8080,rules:readFileSync(resolve(root,'firestore.rules'),'utf8')}});
  await env.clearFirestore();
  publicDb = env.unauthenticatedContext().firestore();
  alice = env.authenticatedContext('alice').firestore();
  bob = env.authenticatedContext('bob').firestore();
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const writes = [];
    for(let i=0; i<60; i++) {
      const season = i<30 ? 1998 : i<45 ? 1999 : 2025;
      const id = `${season}-${String(i+1).padStart(2,'0')}-gp`;
      const data = {raceId:id,season,decade:Math.floor(season/10)*10,completed:true,sessionKind:'gp',
        rated:i%7!==0, ratingCount:i%7, averageRating:i%11/2, writtenReviewCount:i%5,
        raceDate:Timestamp.fromMillis(Math.floor(i/3)*86400000),sourceMeetingKey:i+1};
      races.push({id,...data});
      writes.push(setDoc(doc(db,`communityRaces/${id}`),data));
    }
    writes.push(setDoc(doc(db,'communityRaces/2026-01-gp'),{completed:false}));
    const seed = {
      'communityUsers/alice':{username:'Alice',uid:'alice'},
      'communityAccounts/alice':{termsVersion:'private',guidelinesVersion:'private',acceptedAt:Timestamp.now(),fanProfile:{team:'ferrari',showStats:false}},
      'communityAccounts/alice/ratings/1998-01-gp':{reviewId:'opaque-review'},
      'communityAccounts/alice/blocks/bob':{targetUid:'bob'},
      'communityUsernames/alice':{uid:'alice'},
      'communityReports/report':{reporterUid:'alice',targetUid:'bob'},
      'communityModerationArchive/archive':{authorUid:'alice'},
      'communityModerationEvents/event':{targetUid:'alice'},
      'communityDeletionJobs/alice':{phase:'comments'},
      'communityCatalog/1998':{season:1998},
      'communityFanLists/list':{authorUid:'alice', title:'Private list', published:false},
      'communityFanLists/list/fanListLikes/alice':{likerUid:'alice'},
      'communityAccounts/alice/fanFollowing/bob':{targetUid:'bob', muted:true},
    };
    for (const [path,value] of Object.entries(seed)) writes.push(setDoc(doc(db,path),value));
    for(let i=0;i<45;i++) {
      const id = `review-${String(i).padStart(2,'0')}`;
      writes.push(setDoc(doc(db,`communityRaces/1998-01-gp/reviews/${id}`),{feedVisible:true,createdAt:Timestamp.fromMillis(Math.floor(i/3)*1000)}));
      writes.push(setDoc(doc(db,`communityRaces/1998-01-gp/reviews/review-00/comments/root-${String(i).padStart(2,'0')}`),{parentId:'',createdAt:Timestamp.fromMillis(Math.floor(i/3)*1000)}));
      if(i<25) writes.push(setDoc(doc(db,`communityRaces/1998-01-gp/reviews/review-00/comments/child-${String(i).padStart(2,'0')}`),{parentId:'root-00',createdAt:Timestamp.fromMillis(Math.floor(i/3)*1000)}));
    }
    await Promise.all(writes);
  });
});
after(async () => { if(env) await env.cleanup(); });

for(const path of ['communityUsers/alice','communityCatalog/1998','communityRaces/1998-01-gp','communityRaces/1998-01-gp/reviews/review-00','communityRaces/1998-01-gp/reviews/review-00/comments/root-00']) {
  test(`anonymous public read: ${path}`,async()=>assertSucceeds(getDoc(doc(publicDb,path))));
}
for(const path of ['communityAccounts/alice','communityAccounts/alice/ratings/1998-01-gp','communityAccounts/alice/blocks/bob']) {
  test(`private owner read: ${path}`,async()=>assertSucceeds(getDoc(doc(alice,path))));
  test(`anonymous private read denied: ${path}`,async()=>assertFails(getDoc(doc(publicDb,path))));
  test(`other user private read denied: ${path}`,async()=>assertFails(getDoc(doc(bob,path))));
}
for(const path of ['communityUsernames/alice','communityReports/report','communityModerationArchive/archive','communityModerationEvents/event','communityDeletionJobs/alice','unknown/item','communityRaces/2026-01-gp','communityRaces/2026-01-gp/reviews/missing','communityRaces/2026-01-gp/reviews/missing/comments/missing']) {
  for(const [name,db] of [['anonymous',()=>publicDb],['authenticated',()=>bob]]) {
    test(`${name} forbidden read: ${path}`,async()=>assertFails(getDoc(doc(db(),path))));
  }
}
for(const path of ['communityRaces/1998-01-gp','communityRaces/1998-01-gp/reviews/spoof','communityRaces/1998-01-gp/reviews/review-00/comments/spoof','communityUsers/alice','communityUsernames/forged','communityReports/forged','communityAccounts/alice','communityAccounts/alice/blocks/forged','communityCatalog/1900','unknown/item']) {
  for(const [name,db] of [['anonymous',()=>publicDb],['authenticated',()=>alice]]) {
    test(`${name} direct write denied: ${path}`,async()=>assertFails(setDoc(doc(db(),path),{completed:true,ratingCount:100,authorUid:'bob',catalogSource:'kaggle_legacy'})));
  }
}
test('unconstrained race list cannot expose uncompleted content',async()=>assertFails(getDocs(collection(publicDb,'communityRaces'))));
test('historical mapping and detail lookups',async()=> {
  const docs = await getDocs(query(collection(publicDb,'communityRaces'),where('completed','==',true),where('sourceMeetingKey','==',1),limit(1)));
  assert.equal(docs.docs[0].id,'1998-01-gp');
  assert.equal((await getDoc(doc(publicDb,`communityRaces/${docs.docs[0].id}`))).data().season,1998);
});

const sorts = {
  highest:[['rated','desc'],['averageRating','desc'],['ratingCount','desc'],['raceDate','desc']],
  lowest:[['rated','desc'],['averageRating','asc'],['ratingCount','desc'],['raceDate','desc']],
  mostRated:[['ratingCount','desc'],['raceDate','desc']],
  mostReviewed:[['writtenReviewCount','desc'],['ratingCount','desc'],['raceDate','desc']],
  newest:[['raceDate','desc'],['ratingCount','desc']],
  oldest:[['raceDate','asc'],['ratingCount','desc']],
};
const indexConfig=JSON.parse(readFileSync(resolve(root,'firestore.indexes.json'),'utf8'));
async function pages(db,path,constraints,size) {
  let cursor; const ids=[],sizes=[];
  for(let page=0;page<10;page++) {
    const next = await getDocs(query(collection(db,path),...constraints,...(cursor?[startAfter(cursor)]:[]),limit(size)));
    ids.push(...next.docs.map(x=>x.id)); sizes.push(next.size);
    if(next.size<size) return {ids,sizes};
    cursor=next.docs.at(-1);
  }
  throw Error('pagination did not terminate');
}
function compare(fields) {
  return (a,b)=> {
    for(const [field,direction] of [...fields,['id','asc']]) {
      const av = field==='raceDate'?a[field].toMillis():a[field], bv=field==='raceDate'?b[field].toMillis():b[field];
      const d = av < bv ? -1 : av > bv ? 1 : 0;
      if(d) return direction==='asc'?d:-d;
    }
    return 0;
  };
}
for(const [name,fields] of Object.entries(sorts)) {
  for(const [scope,filter] of [['all',null],['season',['season',1998]],['decade',['decade',1990]]]) {
    test(`ranking ${name}/${scope}: 25-row pages retain sort, no skips or duplicates`,async()=> {
      const constraints=[where('completed','==',true),...(filter?[where(filter[0],'==',filter[1])]:[]),...fields.map(([f,d])=>orderBy(f,d)),orderBy(documentId(),'asc')];
      const result=await pages(publicDb,'communityRaces',constraints,25);
      const expected=races.filter(r=>!filter||r[filter[0]]===filter[1]).sort(compare(fields)).map(r=>r.id);
      assert.deepEqual(result.ids,expected);
      assert.equal(new Set(result.ids).size,expected.length);
      assert.equal(result.sizes[0],25);
      // Emulator accepts unindexed queries, so verify each actual query has a deployable composite too.
      const signature=[['completed','ASCENDING'],...(filter?[[filter[0],'ASCENDING']]:[]),...fields.map(([f,d])=>[f,d==='asc'?'ASCENDING':'DESCENDING']),['__name__','ASCENDING']];
      assert(indexConfig.indexes.some(index=>index.collectionGroup==='communityRaces'&&index.queryScope==='COLLECTION'&&JSON.stringify(index.fields.map(f=>[f.fieldPath,f.order]))===JSON.stringify(signature)),`missing index for ${name}/${scope}`);
    });
  }
}
test('reviews 20-row cursors retain newest-first timestamp and ID ties',async()=> {
  assert(indexConfig.indexes.some(x=>x.collectionGroup==='reviews'&&x.queryScope==='COLLECTION'&&JSON.stringify(x.fields.map(f=>[f.fieldPath,f.order]))===JSON.stringify([['feedVisible','ASCENDING'],['createdAt','DESCENDING'],['__name__','DESCENDING']])));
  const result=await pages(publicDb,'communityRaces/1998-01-gp/reviews',[where('feedVisible','==',true),orderBy('createdAt','desc'),orderBy(documentId(),'desc')],20);
  assert.deepEqual(result.sizes,[20,20,5]);
  assert.deepEqual(result.ids,Array.from({length:45},(_,i)=>`review-${String(44-i).padStart(2,'0')}`));
});
for(const parent of ['', 'root-00']) {
  test(`comments parent=${parent}: 20-row oldest-first branch cursors`,async()=> {
    assert(indexConfig.indexes.some(x=>x.collectionGroup==='comments'&&x.queryScope==='COLLECTION'&&JSON.stringify(x.fields.map(f=>[f.fieldPath,f.order]))===JSON.stringify([['parentId','ASCENDING'],['createdAt','ASCENDING'],['__name__','ASCENDING']])));
    const constraints=[where('parentId','==',parent),orderBy('createdAt'),orderBy(documentId())];
    const result=await pages(publicDb,'communityRaces/1998-01-gp/reviews/review-00/comments',constraints,20);
    const count=parent?25:45,prefix=parent?'child':'root';
    assert.deepEqual(result.ids,Array.from({length:count},(_,i)=>`${prefix}-${String(i).padStart(2,'0')}`));
    const reexpanded=await pages(publicDb,'communityRaces/1998-01-gp/reviews/review-00/comments',constraints,20);
    assert.deepEqual(reexpanded,result);
  });
}

for(const [group,field] of [['reviews','authorUid'],['comments','authorUid'],['blocks','targetUid']]) {
  test(`account deletion collection-group index: ${group}/${field}`,()=> {
    assert(indexConfig.fieldOverrides.some(x=>x.collectionGroup===group&&x.fieldPath===field&&x.indexes.some(i=>i.queryScope==='COLLECTION_GROUP'&&i.order==='ASCENDING')));
  });
}

for (const [name, context] of [['guest', () => publicDb], ['owner', () => alice], ['other user', () => bob]]) {
  test(`${name}: cross-race review queries are callable-only`, async () => {
    const group = collectionGroup(context(), 'reviews');
    await assertFails(getDocs(query(group, where('hasReview', '==', true), orderBy('createdAt', 'desc'), limit(8))));
    await assertFails(getDocs(query(group, where('authorUid', '==', 'alice'), where('hasReview', '==', true),
      orderBy('createdAt', 'desc'), limit(8))));
  });
}
test('fan profile settings remain owner-private and use a trusted write', async () => {
  const path = 'communityAccounts/alice';
  await assertFails(getDoc(doc(publicDb, path)));
  await assertFails(getDoc(doc(bob, path)));
  const owner = await assertSucceeds(getDoc(doc(alice, path)));
  assert.equal(owner.get('fanProfile.team'), 'ferrari');
  await assertFails(setDoc(doc(alice, path), {fanProfile:{showStats:true}}, {merge:true}));
  const profile = await assertSucceeds(getDoc(doc(publicDb, 'communityUsers/alice')));
  assert.equal(profile.get('fanProfile'), undefined);
});

for (const [name, context] of [['guest', () => publicDb], ['owner', () => alice], ['other fan', () => bob]]) {
  test(`${name}: social edges and raw lists are callable-only`, async () => {
    for (const path of ['communityFanLists/list', 'communityFanLists/list/fanListLikes/alice',
      'communityAccounts/alice/fanFollowing/bob']) {
      await assertFails(getDoc(doc(context(), path)));
      await assertFails(setDoc(doc(context(), path), { published: true }));
    }
    await assertFails(getDocs(query(collection(context(), 'communityFanLists'), where('published', '==', true), limit(8))));
  });
}
