# Multi-chat coordination protocol

This directory is the shared coordination board for GPT, ChatGPT, Codex, DeepSeek-assisted agents, and human contributors.

## Two kinds of records

- `coordination/tasks/` contains complete work orders: goal, scope, acceptance criteria, dependencies, and verification.
- `coordination/active/` contains one small claim per active writer. Claims state ownership, allowed paths, exclusive actions, and lifecycle status.

Use `coordination/templates/task.template.json` to write a task specification. Use `coordination/schemas/task.schema.json` for active claims.

## Required workflow

1. Read repository `AGENTS.md`, this file, all current task specifications relevant to your work, and every JSON claim in `coordination/active/`.
2. Refresh the shared board branch before claiming. Initially that branch is `feature/chat-coordination-layer`; after this branch is merged, use `main` unless the maintainer names another shared board branch.
3. Create your own claim at `coordination/active/<id>.json` on the shared board branch **before** editing source. Never edit another agent's claim.
4. Run `python scripts/coordination_guard.py check` on a checkout containing the refreshed board. Resolve exclusive-action conflicts before work. Path overlaps are warnings and require coordination of exact files/hunks.
5. Work only within the paths in your claim. Re-read shared files immediately before changing them. Keep commits scoped to your own files.
6. Run focused tests and the guard again. Update your own claim to `completed`, `blocked`, or `stopped` when that state is real. Completed claims may be moved to `coordination/archive/` as cleanup.
7. Report changed files, commit/PR links, exact checks run, results, and unresolved risks.

## Claim fields

Required: `id`, `title`, `goal`, `paths`, `exclusive_actions`, `status`.
Optional: `blocked_by`.
Statuses: `active`, `blocked`, `completed`, `stopped`.

Paths must be repository-relative and cannot be absolute, contain drive prefixes, wildcards, control characters, or `.`/`..` segments. Equal and ancestor/descendant paths overlap. Path overlap is advisory; an exact exclusive-action collision is an error.

## Concurrency and trust limitations

The checker detects conflicts in claims visible in the same board snapshot. It is **not** a distributed mutex: two independent clients can race while publishing claims, and a branch-local claim is invisible to agents reading another branch. All agents must publish claims to the same designated shared board branch and refresh it before work. For truly atomic exclusion, use a server-side atomic claim service or one designated writer.

A claim is coordination metadata, not a filesystem lock, sandbox, approval, or permission to touch secrets or external systems. Never infer that a claim is stale from age or silence alone. Never force-push or rewrite shared history.

## Commands

```sh
python scripts/coordination_guard.py check
python scripts/coordination_guard.py check --json
python -m unittest discover -s scripts -p 'test_coordination_guard.py' -v
```

The checker is read-only and uses only Python's standard library. GitHub Actions runs its unit tests and claim validation for relevant changes.
