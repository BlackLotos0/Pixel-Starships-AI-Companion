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
