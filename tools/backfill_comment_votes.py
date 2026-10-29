#!/usr/bin/env python3
"""Preview missing comment vote aggregates; writes require an explicit --apply.

Use ADC for the personal racedash99 project, or an explicitly selected demo
project with a local Firestore emulator. Existing fields are never replaced.
"""
import argparse
import json
import os
from urllib.parse import urlsplit

FIELDS = ('upvoteCount', 'downvoteCount', 'voteScore')


def validate_target(project, emulator_host=''):
    if emulator_host:
        endpoint = urlsplit('//' + emulator_host)
        if (endpoint.hostname not in ('localhost', '127.0.0.1', '::1') or not endpoint.port
                or endpoint.path or endpoint.username or endpoint.password):
            raise ValueError('Only a local Firestore emulator is allowed')
    if project != 'racedash99' and not (project.startswith('demo-') and emulator_host):
        raise ValueError('Select racedash99 or an explicit demo project with a local emulator')


def missing_fields(data):
    up, down = data.get('upvoteCount', 0), data.get('downvoteCount', 0)
    if type(up) is not int or type(down) is not int or min(up, down) < 0:
        raise ValueError('invalid comment vote counts')
    score = data.get('voteScore', up - down)
    if type(score) is not int or score != up - down:
        raise ValueError('invalid comment vote score')
    defaults = dict(upvoteCount=up, downvoteCount=down, voteScore=score)
    return {key: value for key, value in defaults.items() if key not in data}


def backfill(store, *, apply=False):
    from firebase_admin import firestore
    validate_target(store.project, os.environ.get('FIRESTORE_EMULATOR_HOST', ''))
    totals = dict(scanned=0, missing=0, partial=0, invalid=0, updated=0)
    targets = []
    for doc in store.collection_group('comments').stream():
        parts = doc.reference.path.split('/')
        if len(parts) != 6 or parts[0] != 'communityRaces' or parts[2] != 'reviews' or parts[4] != 'comments':
            continue
        totals['scanned'] += 1
        try:
            fields = missing_fields(doc.to_dict())
        except ValueError:
            totals['invalid'] += 1
            continue
        if fields:
            totals['missing'] += 1
            totals['partial'] += int(len(fields) < len(FIELDS))
            targets.append(doc.reference)
    if not apply:
        return totals
    if totals['invalid']:
        raise ValueError(f"{totals['invalid']} invalid comment aggregates; no writes applied")

    @firestore.transactional
    def fill(tx, ref):
        data = ref.get(transaction=tx).to_dict()
        fields = missing_fields(data) if data is not None else {}
        if fields:
            tx.update(ref, fields)
        return bool(fields)

    for ref in targets:
        totals['updated'] += int(fill(store.transaction(max_attempts=10), ref))
    return totals


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--project', required=True)
    parser.add_argument('--apply', action='store_true')
    args = parser.parse_args()
    try:
        validate_target(args.project, os.environ.get('FIRESTORE_EMULATOR_HOST', ''))
        import firebase_admin
        from firebase_admin import firestore
        firebase_admin.initialize_app(options={'projectId': args.project})
        totals = backfill(firestore.client(), apply=args.apply)
        print(json.dumps(dict(project=args.project, apply=args.apply, **totals), sort_keys=True))
        if totals['invalid']:
            parser.exit(1, 'Invalid aggregates require review before applying the migration.\n')
    except ValueError as error:
        parser.exit(1, f'Comment vote backfill stopped: {error}\n')


if __name__ == '__main__':
    main()
