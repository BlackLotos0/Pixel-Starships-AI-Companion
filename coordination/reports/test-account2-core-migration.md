# Account 2 — Core schema and battle-history migration hardening

**Issue:** [#15](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/issues/15)  
**Implementation branch:** `feature/account2-core-migration-pr`  
**Coordination branch:** `feature/chat-coordination-layer`  
**Claim:** `coordination/active/openai-gpt6-core-migration.json`  
**Implementation status:** Partially implemented; blocked pending maintainer approval for the app migration test dependency and fresh PR CI.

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

### F-06 — Missing per-record prediction could fall back to a false neutral value
**Severity:** Medium  
**Evidence:** `getLearningModel()` previously fell back to `ctx.model_win_probability` when the outer `predicted` field was absent, while the current v2 context contract stores `base_probability`.  
**Impact:** A partial v2 record could be treated as a 0.5 prediction even when a valid base probability was stored, distorting learning inputs.  
**Action:** Addressed: learning now falls back to `ctx.base_probability` first, and a present but malformed outer `predicted` value produces a diagnostic and is excluded from learning.

## Verification

- Source and coordination instructions were inspected through the GitHub repository API.
- A local `git clone` was attempted but failed because this execution environment could not resolve `github.com` (DNS failure).
- GitHub Actions Coordination Guard run [#52587631427](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52587631427) **passed** on commit `8d2da749f87e46cd3fdde50ede0b040b3b93707a`: Python compilation, schema JSON parsing, all 12 coordination unit tests, and active-claim validation succeeded.
- Android CI run [#52587557577](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52587557577) completed the step `Test core and build debug APK` successfully. That step runs `./gradlew :core:selfTest :app:assembleDebug`; APK metadata/signature verification also completed successfully. Remaining workflow steps (artifact/release publication and emulator smoke test) were still in progress at the time of this update.
- The preceding guard run [#52587557862](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52587557862) failed because the claim used the invalid path `app/src/test/` with a trailing slash. The claim was corrected to `app/src/test`, and the subsequent run passed.
- Android CI run [#52587557577](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52587557577) was still in progress at the time of this report update. Its Core self-test and APK build result are not yet confirmed.
- The app migration test suite is not configured as described in F-05. No claim is made that app migration tests were run.
- A separate draft PR [#24](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/24) was opened from `feature/account2-core-migration-pr` into the shared coordination branch `feature/chat-coordination-layer`. It contains only the three implementation/test source files; the report and claim remain on the coordination branch. Do not merge until fresh PR CI completes and the app-test scope gap is resolved.

## Remaining work

1. Obtain a working checkout or CI execution path and run the coordination guard and focused Core tests.
2. Resolve the app test-harness scope gap and add migration tests for v1→v2, malformed/partial records, idempotency, future schemas, and `ctx`/legacy conflicts.
3. Review the final diff and fresh PR CI on [PR #24](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/24). Do not merge.
