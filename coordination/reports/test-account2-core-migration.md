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

### F-09 — Android CI did not execute the new app JVM migration tests
**Severity:** High (verification gap)  
**Evidence:** The initial Android workflow update was committed only to the coordination/base branch. The PR head branch still contained the older command `:core:selfTest :app:assembleDebug`; inspection of the workflow on both branches confirmed that PR-triggered runs were therefore not executing `:app:testDebugUnitTest`.  
**Impact:** The seven migration tests were not being run for PR #24 even though the base-branch workflow had been updated. A green run from the old PR-head workflow could not establish migration-test coverage.  
**Action:** Addressed at configuration level after explicit maintainer approval. The allowed-path claim includes `.github/workflows/android.yml`; both `feature/chat-coordination-layer` and `feature/account2-core-migration-pr` now invoke `:core:selfTest :app:testDebugUnitTest :app:assembleDebug`. The PR-head workflow fix is commit `0f5363356e2839b3da9f310ebc39a93110c75317`. Execution remains pending a fresh run whose step name/logs confirm `:app:testDebugUnitTest` actually ran successfully.
### F-10 — BattleContext schema contract checks were compiled but not invoked by the Core self-test task
**Severity:** Medium (test execution gap)  
**Evidence:** `core/build.gradle` defines `:core:selfTest` with `CoreSelfTest` as its sole `mainClass`. The newly added `BattleContextContractTest` has its own `main()` method, but `CoreSelfTest` does not call it. Therefore `:core:selfTest` alone compiles the contract class through `testClasses` but does not execute its assertions.  
**Impact:** The explicit supported/migratable schema predicate checks could remain unexecuted while the Core self-test reports success.  
**Action:** Addressed at workflow level without widening the source-file scope. Both Android workflow branches now run the compiled `BattleContextContractTest` directly after Gradle: `java -cp "core/build/classes/java/test:core/build/classes/java/main" com.blacklotos0.pixelstarships.core.BattleContextContractTest`. The PR-head workflow fix is commit `f0207731cbc204ef124215cefb289f300d49d122`; CI execution remains pending.

### F-11 — Android CI published public GitHub Releases from pull-request builds
**Severity:** High (public distribution side effect)  
**Evidence:** The `Publish public debug APK download` step used `softprops/action-gh-release@v2` without an event/ref condition, although the workflow triggers on both `push` and `pull_request`. GitHub Actions runs [#52590038276](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590038276) and [#52590774926](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590774926) were both `pull_request` events and reached/completed the public-release step. The corresponding public releases [debug-build-257](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/releases/tag/debug-build-257) and [debug-build-263](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/releases/tag/debug-build-263) were confirmed through the Releases API; debug-build-257 contains an uploaded `app-debug.apk` asset.  
**Impact:** Unreviewed pull-request builds were published as public releases/tags, and at least one PR-built APK was attached to a public release.  
**Action:** Addressed at workflow level. Both branches now gate public release publication to `push` on `refs/heads/main`; pull-request builds still publish the normal Actions artifact but skip public release creation. PR-head workflow commit: `988e41a925e38217871a76740cf7f55079aca7aa`. The already-created public releases are intentionally left untouched; deleting or retracting them is a separate consequential action and has not been performed. CI confirmation of the new guard remains pending.

## Verification

- Final scope review against Issue #15 found and corrected an initial test-path deviation: schema policy assertions now live in the explicitly allowed `BattleContextContractTest.java`; `CoreSelfTest.java` has no task diff.

- Source and coordination instructions were inspected through the GitHub repository API; all live claims on the shared board were reviewed before the scope extension.
- Maintainer explicitly approved adding the app test dependency on 2026-12-29. The shared claim was refreshed to include `app/build.gradle` and returned to `active`.
- A local `git clone` was attempted earlier but failed because this execution environment could not resolve `github.com`; source and test execution therefore rely on GitHub Actions.
- GitHub Actions Coordination Guard run [#52587631427](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52587631427) **passed** before the scope extension. The refreshed Coordination Guard run is pending/needs confirmation.
- Android CI on earlier source commit `226201578c35aa839906d6f4f696334012fbd558` passed `:core:selfTest :app:assembleDebug`, APK metadata/signature verification, and debug artifact publication. That earlier run did not include the newly added app migration tests.
- The workflow on the PR head was separately checked and found still using the old Gradle command; this discrepancy was fixed in PR-head commit `0f5363356e2839b3da9f310ebc39a93110c75317`. The base and PR-head workflows now both include `:app:testDebugUnitTest`. Android CI run [#52590652613](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590652613) was created before that PR-head fix and its observed step name was still `Test core and build debug APK`; it is not valid evidence for app migration test execution. A fresh run for commit `0f5363356e2839b3da9f310ebc39a93110c75317` has not yet appeared in the run list. **The seven new JVM migration tests have not yet been confirmed as passing; no app-test success is claimed.**
- No merge has been performed. PR #24 remains a draft targeting `feature/chat-coordination-layer`.

## Remaining work

1. Confirm the new Android CI run executes and passes `:app:testDebugUnitTest`, `:core:selfTest`, and APK assembly; fix any failures and rerun.
2. Confirm the coordination guard on the refreshed shared-board claim.
3. Review the final diff and fresh PR CI on [PR #24](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/pull/24). Do not merge.








### Latest CI status — 2026-12-29 (checked 19:01 UTC)

- Android CI run [#52590038276](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590038276), PR head `0b4cda0a759acdfe64914e8fb2fa9f8399eaf7bf`: the combined `:core:selfTest :app:testDebugUnitTest :app:assembleDebug` step passed; APK metadata/signature verification and debug artifact publication passed. The emulator smoke-test step remains in progress. This run predates the release-step guard and did publish public release `debug-build-257` with an `app-debug.apk` asset.
- Android CI run [#52590774926](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52590774926), PR head `0f5363356e2839b3da9f310ebc39a93110c75317`: the combined Core/app JVM test and debug APK build step passed, as did APK metadata/signature verification and debug artifact publication. Its public-release step was in progress at the last check; public release `debug-build-263` was subsequently confirmed to exist. This run predates the direct schema-contract execution and release guard commits.
- Public Releases API inspection confirmed the unintended PR-run releases `debug-build-257` and `debug-build-263`; the former has an uploaded debug APK asset. No release/tag has been deleted or modified.
- The latest Android CI run for the final PR head `988e41a925e38217871a76740cf7f55079aca7aa` is [#52591002696](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52591002696), still queued at the last check. It must execute to confirm the release guard is skipped on PR and the exact final-head test sequence passes.
- Coordination Guard runs [#52591020472](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52591020472) (PR) and [#52591011347](https://github.com/BlackLotos0/Pixel-Starships-AI-Companion/actions/runs/52591011347) (push) are still queued. The refreshed claim remains `active`; PR #24 remains open and draft. No merge has been performed.
