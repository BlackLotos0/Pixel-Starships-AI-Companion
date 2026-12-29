# Account 2 — Core schema and battle-history migration hardening

**Issue:** [#15](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/issues/15)  
**Implementation branch:** `feature/account2-core-migration-pr`  
**Coordination branch:** `feature/chat-coordination-layer`  
**Claim:** `coordination/active/openai-gpt6-core-migration.json`  
**Implementation status:** Implementation and focused JVM tests added; CI verification pending.

## Scope reviewed

- `core/src/main/java/com/blacklotos0/pixelstarships/core/BattleContext.java`
- `app/src/main/java/com/blacklotos0/pixelstarships/BattleHistoryController.java`
- `core/src/test/java/com/blacklotos0/pixelstarships/core/BattleContextContractTest.java`
- `app/src/test/java/com/blacklotos0/pixelstarships/BattleHistoryMigrationTest.java`
- `app/build.gradle`

The task's allowed source/test paths were respected, including the later maintainer-approved `.github/workflows/android.yml` extension for app unit-test execution. An initial out-of-scope addition to `CoreSelfTest` was identified during the final scope check, removed, and replaced with the explicitly permitted `BattleContextContractTest.java`. No UI navigation, Research Engine, network synchronization, or catalog files were changed.

## Changes made

1. `BattleContext` now exposes explicit predicates for the currently supported schema and known migration-source versions. Future versions are not classified as migratable.
2. `BattleHistoryController.getHistory()` now validates outer `schema` and `record_version` as numeric integer versions before migration. Unknown, invalid, and future versions are retained without being rewritten.
3. Nested `ctx.schema` is checked. Known v1 contexts are normalized to v2 only when required fields have valid types and ranges; v2 contexts are validated before use.
4. Legacy `model_context` conversion no longer fills missing attack/defense/probability fields with fabricated zero or 0.5 defaults. Incomplete or malformed legacy contexts are retained unchanged.
5. Records containing both `ctx` and `model_context` are preserved unchanged for explicit conflict resolution instead of silently preferring one.
6. Unsupported or malformed records are shown with a diagnostic label in the history list and are excluded from crew feedback, learning, and scenario statistics.
7. `BattleContextContractTest` includes focused checks for current, legacy, future, and invalid `BattleContext` schema classifications.
8. Extracted `BattleHistoryController.HistoryMigration` as a pure JSON component; `getHistory()` delegates persistence to it, preserving the existing SharedPreferences file/key.
9. Added JUnit 4.13.2 and `org.json:json:20240303` test dependencies and seven JVM tests covering v1 context conversion, legacy `model_context` conversion, idempotency, partial/corrupt input, future outer/nested versions, conflicting fields, invalid version types, and non-object rows.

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

### F-05 — App migration tests initially lacked a configured unit-test dependency
**Severity:** Medium  
**Evidence:** At initial inspection, `app/build.gradle` had no `testImplementation` dependency and `app/src/test/` was absent.
**Impact:** The migration contract could not be verified through focused Android-module JVM tests.
**Action:** Addressed after explicit maintainer approval on 2026-12-29: added JUnit 4.13.2 and `org.json:json:20240303` test dependencies, plus `BattleHistoryMigrationTest`. CI results are recorded below once available.

### F-06 — Missing per-record prediction could fall back to a false neutral value
**Severity:** Medium  
**Evidence:** `getLearningModel()` previously fell back to `ctx.model_win_probability` when the outer `predicted` field was absent, while the current v2 context contract stores `base_probability`.  
**Impact:** A partial v2 record could be treated as a 0.5 prediction even when a valid base probability was stored, distorting learning inputs.  
**Action:** Addressed: learning now falls back to `ctx.base_probability` first, and a present but malformed outer `predicted` value produces a diagnostic and is excluded from learning.

### F-07 — Successful legacy conversion initially retained the legacy field and was then diagnosed as a conflict
**Severity:** Medium  
**Evidence:** The first extracted migration implementation added the normalized `ctx` field but left `model_context` on the same record, while the status classifier correctly treats simultaneous fields as unresolved conflict.
**Impact:** A successfully converted legacy record would have remained excluded from learning and displayed as conflicted.
**Action:** Addressed: successful conversion now removes `model_context` from the copied record only after all required legacy values validate. A dedicated regression assertion verifies the legacy field is removed; failed/partial conversions remain byte-for-byte represented in the stored JSON.

### F-08 — Legacy context migration could discard unknown metadata
**Severity:** Medium  
**Evidence:** Review of the extracted legacy conversion showed it constructed a new context from a fixed set of fields, so additional properties stored in `model_context` would not be copied into the normalized context.
**Impact:** Historical metadata not currently understood by this app version could be lost during an otherwise successful migration.
**Action:** Addressed: conversion now starts from a deep JSON copy of the complete legacy context and overwrites only normalized schema/contract fields. The legacy conversion test asserts that an unrecognized `legacy_note` survives.

### F-09 — Android CI does not execute the new app JVM migration tests
**Severity:** High (verification gap)  
**Evidence:** The current `.github/workflows/android.yml` runs `:core:selfTest :app:assembleDebug`; it has no `:app:testDebugUnitTest` step. The seven tests in `BattleHistoryMigrationTest` therefore compile only if Gradle's assemble task happens to include test compilation (it does not establish execution), and their assertions are not run by this workflow.  
**Impact:** The task's migration behavior remains unverified by CI even if the Android build succeeds. A green Android CI result alone cannot be reported as proof that the seven regression tests pass.  
**Action:** Addressed after explicit maintainer approval on 2026-12-29. Added `.github/workflows/android.yml` to the active claim's allowed paths and changed the Android CI Gradle invocation to run `:core:selfTest :app:testDebugUnitTest :app:assembleDebug`. Execution remains pending until the new CI run completes successfully.

## Verification

- Final scope review against Issue #15 found and corrected an initial test-path deviation: schema policy assertions now live in the explicitly allowed `BattleContextContractTest.java`; `CoreSelfTest.java` has no task diff.

- Source and coordination instructions were inspected through the GitHub repository API; all live claims on the shared board were reviewed before the scope extension.
- Maintainer explicitly approved adding the app test dependency on 2026-12-29. The shared claim was refreshed to include `app/build.gradle` and returned to `active`.
- A local `git clone` was attempted earlier but failed because this execution environment could not resolve `github.com`; source and test execution therefore rely on GitHub Actions.
- GitHub Actions Coordination Guard run [#52587631427](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52587631427) **passed** before the scope extension. The refreshed Coordination Guard run is pending/needs confirmation.
- Android CI on earlier source commit `226201578c35aa839906d6f4f696334012fbd558` passed `:core:selfTest :app:assembleDebug`, APK metadata/signature verification, and debug artifact publication. That earlier run did not include the newly added app migration tests.
- The Android CI workflow now explicitly invokes `:app:testDebugUnitTest` between Core self-tests and APK assembly. A test-only documentation comment was committed to the PR head, and the fresh pull-request run is now present as [Android CI #52590038276](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590038276), targeting head `0b4cda0a759acdfe64914e8fb2fa9f8399eaf7bf`; at the latest check it remained **queued** with its `build` job queued. **The seven new JVM migration tests have not yet been confirmed as passing; no app-test success is claimed.**
- No merge has been performed. PR #24 remains a draft targeting `feature/chat-coordination-layer`.

## Remaining work

1. Confirm the new Android CI run executes and passes `:app:testDebugUnitTest`, `:core:selfTest`, and APK assembly; fix any failures and rerun.
2. Confirm the coordination guard on the refreshed shared-board claim.
3. Review the final diff and fresh PR CI on [PR #24](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/24). Do not merge.


### Latest CI status — 2026-12-29

- Android CI [run #52590038276](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590038276) is associated with the current PR head `0b4cda0a759acdfe64914e8fb2fa9f8399eaf7bf`; latest observed status: `queued`, conclusion not yet available.
- Coordination Guard [push run #52589976718](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52589976718) and [pull-request run #52589984829](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52589984829) both remain `queued`, with no conclusions yet.
- PR #24 remains open and draft. The migration claim remains `active`; it must not be marked completed until the relevant CI checks finish and their required steps are verified.
