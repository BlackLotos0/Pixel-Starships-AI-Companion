# Dual-AI Architecture — Pixel Starships AI Companion

## Goal
Coordinate DeepSeek and GPT through GitHub Actions while keeping the Android product offline-first and Gemini-free.

## Components
- Task source: versioned JSON task files under `orchestrator/tasks/`.
- Runner: Python standard-library client in `orchestrator/run_dual_review.py`.
- DeepSeek: first-pass analysis and final reconciliation.
- GPT API: independent audit of claims, gaps, and tests.
- Output: JSON + Markdown report artifact in GitHub Actions.
- Human gate: maintainers decide whether recommendations become source changes.

## Planned next stages
1. Add a deterministic PSS1 catalog loader for Conditions, Actions, research gates, and source metadata.
2. Add a schema validator that rejects unknown IDs and malformed rules before either model sees the data.
3. Add structured JSON output contracts and deterministic diff generation.
4. Add unit tests and Android offline integration tests.
5. Add isolated feature-branch patch proposals; never allow direct writes to main.
6. Add PR creation only after static checks pass, with required human approval before merge.
7. Add a ChatGPT-side GitHub workflow entry point. A ChatGPT conversation cannot be invoked automatically as the same live assistant session; automated GPT participation uses the OpenAI API separately.

## PSS1 evidence policy
Every claim must be tagged as one of:
- `documented`: backed by a versioned source/catalog entry.
- `user_confirmed`: explicitly confirmed observation.
- `inferred`: reasoned but not authoritative.
- `unknown`: evidence is insufficient.

The analyzer must not promote inferred/unknown behavior into a rule. Keep IDs in internal data and technical reports; hide them in ordinary app UI unless the user opens technical details.

## Security and release policy
- Store provider keys only as GitHub Actions secrets.
- Use least-privilege workflow permissions.
- Treat model responses and task text as untrusted.
- Never run model-generated shell commands or code.
- Never auto-merge AI-authored changes.
- Require CI and a human reviewer for source modifications.
