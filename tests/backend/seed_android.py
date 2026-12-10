"""Populate only the local demo emulator after destructive verification finishes."""
import json, os, subprocess, sys
from pathlib import Path
import requests
ROOT=Path(__file__).resolve().parents[2]
assert os.environ['GCLOUD_PROJECT']=='demo-racedash-community'
assert os.environ['FIRESTORE_EMULATOR_HOST']=='127.0.0.1:8080'
assert os.environ['FIREBASE_AUTH_EMULATOR_HOST']=='127.0.0.1:9099'
assert os.environ['FIREBASE_DATABASE_EMULATOR_HOST']=='127.0.0.1:9000'
for url in ['http://127.0.0.1:8080/emulator/v1/projects/demo-racedash-community/databases/(default)/documents','http://127.0.0.1:9099/emulator/v1/projects/demo-racedash-community/accounts']:
 requests.delete(url,timeout=30).raise_for_status()
subprocess.run([sys.executable,str(ROOT/'tools/import_community_catalog.py'),'legacy','--project','demo-racedash-community','--apply'],check=True)
sys.path.insert(0,str(ROOT/'tests/backend'))
from conftest import call,rating,comment
legal=json.loads((ROOT/'functions/legal_versions.json').read_text())
users=[]
for name in ['TracksideFan','ApexReader']:
 r=requests.post('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key',json={'email':name+'@example.test','password':'test-password','returnSecureToken':True},timeout=30)
 r.raise_for_status();u={'uid':r.json()['localId'],'token':r.json()['idToken']}
 call('claimCommunityUsername',u,username=name);call('acceptCommunityTerms',u,**legal);users.append(u)
for raceid in ['1950-01-gp','1998-01-gp','2022-01-gp']:
 r=rating(users[0],race=raceid,value=8,text='An absorbing Grand Prix with plenty to discuss. The strategy and changing race pace made this a memorable weekend.')['reviewId']
 rating(users[1],race=raceid,value=7,text='A fascinating race. The midfield battles kept the action going all afternoon.')
 comment(users[1],r,id='root-comment',race=raceid,text='The closing laps made this one worth revisiting.')
 comment(users[0],r,id='reply-comment',race=raceid,parent='root-comment',text='Agreed. The strategy decisions were especially interesting.')
for ns in ['racedash99-default-rtdb','demo-racedash-community-default-rtdb']:
 requests.put(f'http://127.0.0.1:9000/.settings/rules.json?ns={ns}',json={'rules':{'.read':True,'.write':False}},headers={'Authorization':'Bearer owner'},timeout=30).raise_for_status()
# Keep the real BFF field shapes, with bulky telemetry omitted from this public fixture.
fixture=json.loads((ROOT/'tests/fixtures/android-bff.json').read_text())
for ns in ['racedash99-default-rtdb','demo-racedash-community-default-rtdb']:
 requests.put(f'http://127.0.0.1:9000/season_2026/live_data.json?ns={ns}',json=fixture,headers={'Authorization':'Bearer owner'},timeout=30).raise_for_status()
# Scheduled endpoints are skipped without the Pub/Sub emulator. Call the real catalog writer
# in a separate, loopback-only Admin process so current result journeys can track seeded races.
subprocess.run(
    [sys.executable, "-c", "from main import syncCommunityCatalog; syncCommunityCatalog.__wrapped__(None)"],
    cwd=ROOT / "functions",
    env={**os.environ, "FIREBASE_CONFIG": json.dumps({"projectId": "demo-racedash-community"})},
    check=True,
)
from firebase_admin import initialize_app,firestore
initialize_app(options={'projectId':'demo-racedash-community'})
store=firestore.client()
for raceid in ['1950-01-gp','1998-01-gp','2022-01-gp']:
 reviews=store.collection('communityRaces').document(raceid).collection('reviews')
 review=next(d for d in reviews.stream() if d.to_dict()['commentCount']==2)
 comments=review.reference.collection('comments')
 batch=store.batch()
 from datetime import datetime,timezone,timedelta
 stamp=datetime(2020,1,1,tzinfo=timezone.utc)
 for i in range(6):
  deleted=i==2
  batch.set(comments.document(f'deep-{i}'),dict(authorUid='' if deleted else users[0]['uid'],username='' if deleted else 'TracksideFan',parentId='root-comment' if i==0 else f'deep-{i-1}',text='' if deleted else f'Visual depth {i+1}. Strategy discussion remains readable at every nesting level.',createdAt=stamp,updatedAt=stamp,deleted=deleted,hidden=False,childCount=int(i<5),upvoteCount=0,downvoteCount=0,voteScore=0,voteRevision=0))
 for i in range(25):
  batch.set(comments.document(f'page-{i:02d}'),dict(authorUid=users[0]['uid'],username='TracksideFan',parentId='root-comment',text=f'Pagination reply {i+1}: a second perspective on this Grand Prix.',createdAt=stamp+timedelta(days=1,seconds=i),updatedAt=stamp,deleted=False,hidden=False,childCount=0,upvoteCount=0,downvoteCount=0,voteScore=0,voteRevision=0))
 batch.update(comments.document('root-comment'),{'childCount':27})
 batch.update(review.reference,{'commentCount':33})
 batch.update(store.collection('communityRaces').document(raceid),{'commentCount':33})
 batch.commit()
 assert len(list(comments.stream()))==33
print('Demo Android fixtures ready: 1,079 races, 6 reviews, three 33-comment threads and 11 constructors.')
