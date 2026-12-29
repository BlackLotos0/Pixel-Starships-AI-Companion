# Account 1 — Offline catalog and ship-layout integrity

- **Issue:** #21 — Offline catalog and ship-layout data integrity
- **Claim:** `gpt-6-offline-catalog`
- **Scope:** Catalog parsing/caching, layout data validation, focused regression
  tests, and source documentation. No MainActivity navigation, Core battle
  engine, OCR, or game-data invention.

## Findings and changes

| Finding | Resolution |
|---|---|
| The 126-row room snapshot mixes energy-only rows with room references. | `RoomCatalogController` excludes records attributed to `energy-snapshot.md` from the room picker; other rows retain their source section and file. |
| Snapshot row IDs were derived from the display name and array position only. | Offline IDs are namespaced by the snapshot checksum and source-row index. Duplicate names remain distinct; IDs are explicitly documented as local snapshot IDs, not game IDs. |
| Snapshot/API records may lack room dimensions. | Such records remain visibly unknown and the existing planner blocks their placement. No footprint is inferred. |
| Energy records repeat names across levels and sources. | The energy snapshot stays separate from the room picker. The energy calculator matches exact name and level; an inspection found no duplicate name/level pairs in the checked snapshot. |
| Room and hull cache writes could truncate the last valid cache. | Both use Android `AtomicFile` with `openRead()` recovery. Cache envelopes carry schema version, catalog type, retrieval time, and source payload. |
| Existing cache files had no explicit cache schema. | Legacy raw JSON remains readable; new successful refreshes write version 1 envelopes. Unsupported/corrupt envelopes are rejected. |
| Ship records could omit or contain invalid dimensions and still be selectable. | Hull parsing now requires a scalar ID and explicit positive integer `columns`/`rows` within the planner's supported 1–30 range. Invalid rows are excluded and reported. The editor no longer substitutes a hull size when dimensions are absent. |
| No redistributable, verified hull snapshot is established in the repository. | No hull asset was invented or added. First-install offline mode remains an explicitly labeled configurable free grid, not a confirmed hull. |

User profile layouts keep their serialized fields and saved placement dimensions.
Legacy dimension resolution only fills dimensions when the catalog provides a
valid size; unknown catalog data does not overwrite saved geometry.

## Tests added

- `RoomCatalogControllerTest`: energy-only filtering, duplicate-name identity,
  empty/malformed snapshots, and malformed online catalogs.
- `PixyShipCatalogRepositoryTest`: missing/invalid dimensions and IDs,
  duplicate IDs, malformed/empty responses, and source provenance.
- `ShipBuilderControllerTest`: strict hull dimensions, valid masks, and
  preservation of stored placement geometry when catalog dimensions are
  unknown.
- `OfflineCatalogCacheTest`: versioned wrapping, legacy raw-cache compatibility,
  and rejection of wrong catalog types or cache versions.

The test dependencies reuse the already owner-approved JUnit 4.13.2 and
`org.json:json:20240303` coordinates used by PR #24. A GitHub advisory-database
tool was not available in this session; the package-specific REST probe also
returned 404, so no independent advisory result is claimed.
Android CI now invokes `:app:testDebugUnitTest` between the Core self-test and
APK build, so these new unit tests are included in PR CI. Debug release
publishing and signed release builds are limited to pushes on `main`; PR
validation does not publish releases.

## Verification

- `git diff --check` — passed before final report updates.
- Snapshot inspection — 126 source records; 67 energy-only rows filtered from
  the room picker; 59 remaining room references, 8 with source-provided
  dimensions.
- Energy snapshot inspection — no duplicate exact name/level pairs.
- JDK 17 direct compilation and JUnitCore — all four changed test classes ran
  successfully (**12 tests passed**); `CoreSelfTest` also passed when compiled
  and run directly. The temporary app harness used Android API 35 classes and a
  minimal `MainActivity` adapter; it is not a substitute for the Gradle Android
  build.
- `:app:testDebugUnitTest :core:selfTest :app:assembleDebug` — Gradle still
  cannot configure because Android Gradle Plugin 8.7.3 is not cached and
  `dl.google.com` cannot be resolved in this environment. Java 17 is installed.
  No Gradle APK build result is claimed.
- PR #34's first Android CI run is `action_required` with no jobs started;
  the approval endpoint returned HTTP 403 because this same-repository PR is
  not eligible for fork-run approval. No remote CI result is available.
- Coordination guard — passed on the refreshed board. It reports advisory
  overlaps with Account #2's broad `app/src/test`, `app/build.gradle`, and
  Android workflow claim. Exact new test files, dependency declarations, and
  the single CI task-line change were disclosed on Issue #15. The Issue #21 PR
  targets `main`; PR #24 targets `feature/chat-coordination-layer`.

## Remaining verification limits

- PixyShip live response shape and current hull dimensions were not queried.
- Atomic-file crash recovery was not exercised on Android runtime.
- The new JVM tests and APK build remain pending CI because the local Gradle
  plugin could not be resolved.
