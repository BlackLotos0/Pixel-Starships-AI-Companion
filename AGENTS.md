# Instructions for AI contributors

These rules apply to every AI agent and human contributor working in this repository.

## Before changing code
1. Read this file and `coordination/README.md`.
2. Inspect the current implementation and relevant tests before proposing or changing behavior.
3. Register the work as a task under `coordination/active/` before editing. Use `coordination/templates/task.json` and `coordination/schemas/task.schema.json`.
4. List every file or directory that may be modified in the task's `files` field. Treat these paths as exclusive locks.
5. Run `python scripts/coordination_guard.py` and resolve all reported errors before starting.

## Coordination rules
- Never edit a path locked by another active task. Do not assume two agents can safely edit the same file because their changes appear unrelated.
- Keep task IDs unique. Use stable IDs such as `TASK-YYYYMMDD-short-name`.
- Update task status and notes when scope changes. Move completed task records from `active/` to `archive/`; do not silently delete task history.
- Keep tasks actionable and bounded. Split work that touches unrelated subsystems or has an unclear ownership boundary.
- If a conflict cannot be resolved safely, stop and report it rather than editing around the lock.

## Engineering rules
- Preserve existing architecture and public behavior unless the task explicitly authorizes a change.
- Do not replace real behavior with placeholders, mock-only implementations, or text-only representations.
- Trace data end-to-end across producers, consumers, persistence, UI, and simulation before changing integration code.
- Distinguish verified game mechanics, user-provided data, estimates, and unknown values. Never silently promote an estimate to a fact.
- Add or update automated tests for behavior changes and regression fixes.
- Run the narrowest relevant tests first, then the broader available checks. Report commands and actual results; never claim a check passed if it was not run.
- Do not commit secrets, credentials, personal data, generated build output, or unrelated formatting changes.

## Completion
A task is complete only when implementation, tests, documentation (where applicable), and task status are updated. A successful compile alone is not proof that a feature works end-to-end.
