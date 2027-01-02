# Ship-aware AI planner — stage 1
The AI page now offers "Подобрать ИИ для моего корабля". It reads the current local ship snapshot without changing it, groups actual installed rooms by exact name/level, shows the known maximum demand/generation balance and unknown rooms, then generates catalogue-backed candidates for the user's explicitly selected purpose (power, shield-state power checks, target selection, ability). Exact known consumption limits numeric power candidates, generators/zero-demand rooms are excluded in power mode, missing/conflicting energy data remains unknown. All candidates are revalidated against authoritative code/name and selected research constraints. Existing optimizer ranks only explicit hypothetical evaluations and saves a separate scenario; no gameplay compatibility guarantee. Identical room groups share a context; per-instance assignment is not claimed.

Tests: API35 Java compile, CoreSelfTest and all 47 JVM app tests passed, including three new grouping/budget, conflicting-source and research/cap regressions. Real Android CI pending.

## Next requested stages
1. Multi-scenario automatic goal matrix (explicit observed state inputs, independent scenario scores, robust optimization rather than simulated win rate).
2. Cross-room static coordination audit scoped to installed rooms, shared known power supply/demand, missing evidence, conflict candidates; per-instance identity before joint optimization.
3. Ranked diagnostics: conflicting actions, redundant rows, cyclic writes and reset risk only with confirmed context/behavior; provide evidence and unknowns.
4. Confirmed battle outcomes: versioned script and scenario evidence, avoid training on inferred labels, show confidence/revisions; compare before/after predictions against held-out observed records.
5. Repository self-learning is explicitly postponed by maintainer; design later with versioned evidence, code review, validation and approval before modification, not autonomous unsupported rewriting.
