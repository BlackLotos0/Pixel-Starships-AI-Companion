# Task specifications

Store complete, bounded work orders here as one JSON file per task. Start from `../templates/task.template.json`.

A task specification is not the same as an active claim:

- **Task specification** (`coordination/tasks/`): what should be delivered, why, acceptance criteria, dependencies, and verification.
- **Active claim** (`coordination/active/`): which agent currently owns the work and exactly which repository paths/actions it may touch.

Before implementation, an agent must publish an active claim to the shared board branch. Do not begin based only on an unclaimed task specification.

Every specification should state:
1. One measurable goal and relevant project context.
2. Allowed and forbidden paths.
3. Dependencies and any required decisions.
4. Objective acceptance criteria.
5. Exact verification commands or manual checks.
6. Expected deliverables and status.

Task files must not contain API keys, passwords, access tokens, personal data, private chat transcripts, or hidden reasoning. Model-generated recommendations are proposals until reviewed.

## Current review queue

| Task specification | Purpose | Related PR |
|---|---|---|
| `analyzer-pr4-review.json` | Independent logic, tests, provenance and integration review of the full analyzer proposal | [#4](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/4) |
| `pr3-pr4-reconciliation.json` | Resolve overlapping UI changes and define a safe integration order | [#3](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/3), [#4](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/4) |
| `dual-ai-pr2-review.json` | Security and automation-boundary review of the dual-model workflow | [#2](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/2) |

These are queued specifications, not evidence that another GPT session has been started or that the reviews are complete. A chat that accepts a task must first publish its own active claim on the shared board branch.
