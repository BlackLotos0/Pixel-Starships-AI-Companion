# Account 2 — Core schema and battle-history migration hardening

**Issue:** [#15](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/issues/15)  
**Branch:** `feature/chat-coordination-layer`  
**Claim:** `coordination/active/openai-gpt6-core-migration.json`  
**Implementation status:** In progress; verification is incomplete.

## Scope reviewed

- `core/src/main/java/com/blacklotos0/pixelstarships/core/BattleContext.java`
- `app/src/main/java/com/blacklotos0/pixelstarships/BattleHistoryController.java`
- `core/src/test/java/com/blacklotos0/pixelstarships/core/CoreSelfTest.java`
- `app/build.gradle`

The task's allowed source/test paths were respected. No UI navigation, Research Engine, network synchronization, or catalog files were changed.

## Changes made

1. `BattleContext` now exposes explicit predicates for the currently supported schema and known migration-source versions. Future versions are not classified as migratable.
2. `BattleHistoryController.getHistory()` now validates outer `schema` and `record_version` as numeric integer versions before migration. Unknown, invalid, and future versions are retained without being rewritten.
3. Nested `ctx.schema` is checked. Known v1 contexts are normalized to v2 only when required fields have valid types and ranges; v2 contexts are validated before use.
4. Legacy `model_context` conversion no longer fills missing attack/defense/probability fields with fabricated zero or 0.5 defaults. Incomplete or malformed legacy contexts are retained unchanged.
5. Records containing both `ctx` and `model_context` are preserved unchanged for explicit conflict resolution instead of silently preferring one.
6. Unsupported or malformed records are shown with a diagnostic label in the history list and are excluded from crew feedback, learning, and scenario statistics.
7. `CoreSelfTest` includes checks for current, legacy, future, and invalid `BattleContext` schema classifications.

## Findings and severity

### F-01 — Future outer schema versions were silently downgraded
**Severity:** High  
**Evidence:** The previous `getHistory()` implementation used `optInt("schema", 1)` and `optInt("record_version", 1)`, then unconditionally wrote version 2 whenever either value was below 2. It did not reject values greater than 2.  
**Impact:** A newer record could be rewritten as v2, destroying the version signal and making unsupported data appear readable by an older app.  
**Action:** Addressed in the current implementation: only known versions 1 and 2 are accepted for migration; future/invalid versions are preserved and excluded from learning.

### F-02 — Nested context schema was not validated
**Severity:** High  
**Evidence:** The previous migration code inspected whether `ctx` existed but did not read or validate `ctx.schema`.  
**Impact:** A future or malformed context could be consumed as if it were the current v2 contract.  
**Action:** Addressed: nested schema is validated, and known v1 contexts are migrated only after field validation.

### F-03 — Conflicting current and legacy context fields were silently resolved
**Severity:** Medium  
**Evidence:** The previous code selected `ctx` whenever it existed and otherwise selected `model_context`, without detecting that both could be present.  
**Impact:** Divergent historical predictions or ratings could be ignored without a diagnostic.  
**Action:** Addressed conservatively: records containing both representations are left unchanged, surfaced as a conflict in the history list, and excluded from learning until resolved.

### F-04 — Permissive JSON defaults could fabricate migration values
**Severity:** High  
**Evidence:** The previous code used `optInt(..., 0)` and `optDouble(..., 0.5)` for required context values.  
**Impact:** Missing or wrongly typed fields could become plausible-looking zero ratings or a neutral probability, silently changing the meaning of saved user data.  
**Action:** Addressed: migration requires valid numeric values and preserves incomplete records unchanged.

### F-05 — App migration tests currently lack a configured unit-test dependency
**Severity:** Medium  
**Evidence:** The inspected `app/build.gradle` contains Android application configuration and runtime dependencies, but no `testImplementation` dependency. The `app/src/test/` directory was not present on the inspected branch.  
**Impact:** A conventional JUnit migration test cannot be compiled/run without changing the Gradle dependency configuration, which is outside Issue #15's listed allowed paths.  
**Action:** The Core schema policy has coverage in `CoreSelfTest`. Full app migration test coverage remains open; request an explicit scope extension for the app test dependency or an approved existing test harness before adding JUnit-based tests.

## Verification

- Source and coordination instructions were inspected through the GitHub repository API.
- `git clone` was attempted to obtain a local checkout, but failed because the execution environment could not resolve `github.com` (DNS failure).
- Therefore `./gradlew :core:selfTest`, `./gradlew :app:testDebugUnitTest`, and `python scripts/coordination_guard.py check` were **not run**.
- No test/build success is claimed.
- No PR has been opened yet; this branch contains the in-progress commits.

## Remaining work

1. Obtain a working checkout or CI execution path and run the coordination guard and focused Core tests.
2. Resolve the app test-harness scope gap and add migration tests for v1→v2, malformed/partial records, idempotency, future schemas, and `ctx`/legacy conflicts.
3. Review the final diff and open a PR for owner review. Do not merge.
