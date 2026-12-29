# AI work coordination

This directory is the shared source of truth for work ownership and file-level locks across AI and human contributors.

## Layout

- `active/` — currently owned tasks. Every JSON task here holds exclusive locks on its listed paths.
- `tasks/` — queued or proposed tasks that do not currently own locks.
- `archive/` — completed or cancelled task records, retained as project history.
- `templates/` — starter task documents.
- `schemas/` — machine-readable task format.

## Starting work

1. Copy `templates/task.json` to `active/TASK-YYYYMMDD-short-name.json`.
2. Fill in the task ID, owner, scope, and complete list of paths to be changed. Use repository-relative paths and `/` separators.
3. Set `status` to `active`; set `created_at` to an ISO-8601 UTC timestamp.
4. Run `python scripts/coordination_guard.py`.
5. If the guard reports a conflict or malformed task, do not edit the locked files. Resolve the ownership conflict first.

A task in `tasks/` is a proposal only and does not reserve files. Only records in `active/` participate in lock conflict checks. `blocked` tasks continue to hold their locks until moved out of `active/` or their scope is explicitly changed.

## Finishing work

Set the final status (`completed` or `cancelled`), add a concise outcome and verification summary, then move the record from `active/` to `archive/`. Do this in the same change that closes the task so locks are released consistently.

## Guard

Run `python scripts/coordination_guard.py` locally. The `coordination.yml` workflow runs the same guard on pushes and pull requests that touch coordination files or the guard itself.
