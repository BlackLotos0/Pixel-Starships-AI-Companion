# Multi-chat coordination protocol

This directory coordinates multiple GPT/ChatGPT/Codex sessions working in this repository.

## Workflow
1. Read this document and every JSON file in `coordination/active/`.
2. Create one claim in `coordination/active/<task-id>.json` before editing.
3. Run `python scripts/coordination_guard.py check`.
4. Edit only the paths in your claim. Re-read each file immediately before changing it.
5. Run focused tests and the guard again. Mark the claim completed only after verification, then move it to `coordination/archive/`.

## Claim fields
`id`, `title`, `goal`, `paths`, `exclusive_actions`, `status` are required. Status is `active`, `blocked`, `completed`, or `stopped`. Paths must be repository-relative and cannot contain wildcards or `..`. Equal and ancestor/descendant paths overlap. Exact matching exclusive actions conflict.

Do not store prompts, transcripts, reasoning, credentials, API keys, or personal data in claims.

## Concurrency limitation
The checker detects conflicts in claims visible in the checkout; it is not a distributed mutex. Two clients can race after reading the same board. Each chat must refresh the latest shared state before claiming, publish its claim before editing, and never force-push. If strict atomic exclusion is required, use a server-side atomic claim service or one designated writer. Do not describe ordinary Git files as an atomic lock.

## Coordinator policy
Use one coordinator for task assignment and conflict resolution. Prefer one active implementation task; parallelize only substantial, independent work. Claims are advisory boundaries, not filesystem locks. Never silently take over another task's claim. Do not infer that a task is stale from age alone.

## Commands
```sh
python scripts/coordination_guard.py check
python scripts/coordination_guard.py check --json
```

The checker is read-only and uses only Python's standard library.