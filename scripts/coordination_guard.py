#!/usr/bin/env python3
"""Read-only validator and overlap detector for multi-chat task claims."""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ACTIVE = ROOT / 'coordination' / 'active'
STATUSES = {'active', 'blocked', 'completed', 'stopped'}
ID_RE = re.compile(r'^[a-z0-9][a-z0-9-]{2,63}$')
ACTION_RE = re.compile(r'^[a-z0-9][a-z0-9-]{1,63}$')

def norm_path(value):
    value = value.replace('\\\\', '/').strip('/')
    parts = value.split('/')
    if not value or any(p in ('', '.', '..') for p in parts) or any(c in value for c in '*?[]'):
        raise ValueError('must be a repository-relative path without wildcards or dot segments')
    return '/'.join(parts).casefold()

def overlaps(a, b):
    return a == b or a.startswith(b + '/') or b.startswith(a + '/')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', choices=['check'])
    parser.add_argument('--json', action='store_true', dest='as_json')
    args = parser.parse_args()
    errors, warnings, claims = [], [], []
    ACTIVE.mkdir(parents=True, exist_ok=True)
    for file in sorted(ACTIVE.glob('*.json')):
        try:
            data = json.loads(file.read_text(encoding='utf-8'))
        except Exception as exc:
            errors.append(f'{file.relative_to(ROOT)}: invalid JSON: {exc}')
            continue
        if not isinstance(data, dict):
            errors.append(f'{file.relative_to(ROOT)}: claim must be a JSON object')
            continue
        required = {'id', 'title', 'goal', 'paths', 'exclusive_actions', 'status'}
        missing = sorted(required - data.keys())
        if missing:
            errors.append('{}: missing fields: {}'.format(file.relative_to(ROOT), ', '.join(missing)))
            continue
        if not isinstance(data['id'], str) or not ID_RE.fullmatch(data['id']):
            errors.append(f'{file.relative_to(ROOT)}: invalid id')
        if data['status'] not in STATUSES:
            errors.append(f'{file.relative_to(ROOT)}: invalid status')
        if not all(isinstance(data[k], str) and data[k].strip() for k in ('title', 'goal')):
            errors.append(f'{file.relative_to(ROOT)}: title and goal must be non-empty strings')
        if not isinstance(data['paths'], list) or not all(isinstance(x, str) for x in data['paths']):
            errors.append(f'{file.relative_to(ROOT)}: paths must be an array of strings')
            continue
        if not isinstance(data['exclusive_actions'], list) or not all(isinstance(x, str) for x in data['exclusive_actions']):
            errors.append(f'{file.relative_to(ROOT)}: exclusive_actions must be an array of strings')
            continue
        normalized = []
        for item in data['paths']:
            try:
                normalized.append(norm_path(item))
            except ValueError as exc:
                errors.append(f'{file.relative_to(ROOT)}: invalid path {item!r}: {exc}')
        for action in data['exclusive_actions']:
            if not ACTION_RE.fullmatch(action):
                errors.append(f'{file.relative_to(ROOT)}: invalid exclusive action {action!r}')
        if file.stem != data['id']:
            errors.append(f'{file.relative_to(ROOT)}: filename must be {data["id"]}.json')
        if data['status'] in ('active', 'blocked'):
            claims.append((data, normalized, file))
    for i, (a, ap, af) in enumerate(claims):
        for b, bp, bf in claims[i + 1:]:
            if a['id'] == b['id']:
                errors.append(f'duplicate task id {a["id"]}: {af.name} and {bf.name}')
            for x in ap:
                for y in bp:
                    if overlaps(x, y):
                        warnings.append(f'path overlap: {a["id"]} ({x}) <-> {b["id"]} ({y})')
            common = sorted(set(a['exclusive_actions']) & set(b['exclusive_actions']))
            for action in common:
                errors.append(f'exclusive action conflict: {action} ({a["id"]} vs {b["id"]})')
    result = {'ok': not errors, 'active_claims': len(claims), 'errors': errors, 'warnings': warnings}
    if args.as_json:
        print(json.dumps(result, ensure_ascii=False, indent=2))
    else:
        print(f'Claims checked: {result["active_claims"]}')
        for item in warnings: print('WARNING: ' + item)
        for item in errors: print('ERROR: ' + item)
        print('PASS' if result['ok'] else 'FAIL')
    return 0 if result['ok'] else 1

if __name__ == '__main__':
    sys.exit(main())