# Account 1 — Offline catalog and ship-layout data integrity
## Initial audit checkpoint — gpt-6

**Issue:** #21  
**Branch inspected:** `feature/chat-coordination-layer`  
**Claim:** `coordination/active/gpt-6-offline-catalog.json`  
**Status:** Initial evidence review; implementation and runtime verification are not yet complete.

## Scope and evidence inspected

- `RoomCatalogController.java`: cache/asset loading, PixyShip refresh, response parsing.
- `PixyShipCatalogRepository.java`: ship API parsing and private cache lifecycle.
- `ShipBuilderController.java`: read-only inspection of catalog consumption and placement behavior (not an allowed edit path in Issue #21).
- `room-catalog-snapshot.json` and `room-energy-snapshot.json`.
- `docs/room-catalog-sources.md`.
- Coordination instructions and all active-claim JSON files on the shared board branch.

No production files have been changed in this checkpoint.

## Findings

### F-01 — Offline room snapshot mixes layout records with energy-only records
**Severity:** High  
**Evidence:** `room-catalog-snapshot.json` declares schema_version 1 and record_count 126; the parsed records array also contains 126 entries. Only 8 records have explicit positive `width` and `height` fields or a parseable `Размер=WxH` value. The remaining 118 records have neither. Those records include entries whose `source_file` is `energy-snapshot.md`, and whose section is `Оружие и ракетные системы`.  
**Observed behavior:** `RoomCatalogController.parseRoomCatalog()` accepts every object in `records`, assigns it an ID/name/type, and exposes it to the room catalog. `ShipBuilderController.roomDimensions()` returns unknown dimensions for entries without a supported size; placement then blocks them.  
**Impact:** The offline room picker presents a mixed dataset as a room-layout catalog, including many entries that cannot be placed. The user can select a record which then cannot be used in the planner.  
**gpt-6 conclusion:** The snapshot needs a clearly defined record-kind/layout eligibility contract. Energy-only records should not be presented as placeable rooms unless dimensions and layout eligibility are independently confirmed. Do not infer dimensions.

### F-02 — Duplicate room names are not distinguishable in the offline picker
**Severity:** Medium  
**Evidence:** The 126-record snapshot contains repeated room names (for example Missile Launcher, Hangar, Missile Pod, Tactical Hangar and others). The parser creates unique synthetic IDs using `room#<index>`, but the room picker label is based on name and type. Several repeated entries have the same broad section/type while carrying different source descriptions or incomplete fields.  
**Impact:** Users may see visually indistinguishable options for records that have different provenance or data completeness.  
**gpt-6 conclusion:** The catalog should either normalize verified variants into one record with explicit level/provenance fields, or expose a stable distinguishing label. Synthetic row indexes are not a durable semantic identity.

### F-03 — Energy snapshot contains repeated names with separate level/source records
**Severity:** Medium  
**Evidence:** `room-energy-snapshot.json` has schema_version 1, status `partial_verified_snapshot`, and 83 records. Multiple names occur more than once, including Engine, Hangar, Drone Hangar, Tactical Hangar, Photon Phaser and others. The entries can have different level sets, and in some cases different power values or different provenance.  
**Impact:** Name-only consumers or future deduplication can silently collapse distinct records or select a value that does not apply to the installed room level.  
**gpt-6 conclusion:** Repeated names must be treated as level/provenance variants, not blindly merged. A stable composite key and explicit source/confidence semantics should be documented and validated.

### F-04 — Issue acceptance asks for tests outside the declared allowed paths
**Severity:** Coordination blocker  
**Evidence:** Issue #21 asks for tests covering malformed/empty catalogs, offline fallback, cache migration and invalid layouts, but its explicit allowed-path list does not include `app/src/test/`.  
**Impact:** The current claim correctly excludes test paths, so adding tests would violate the stated path boundary.  
**gpt-6 conclusion:** Before adding or modifying tests, the owner/coordinator must extend the allowed paths or publish a separate test claim. No test files will be changed under the current authorization.

## Existing safeguards observed

- Room catalog reads a private cache first, then the bundled asset.
- Network responses are size-bounded and parsed before being persisted.
- The ship builder reads its cached ship catalog before attempting online refresh.
- Placement requires known positive room dimensions; unknown dimensions are not guessed.
- Hull masks are used only when the validator accepts them; otherwise the editor falls back to a free rectangular grid.

These are static code observations, not runtime test results.

## Verification not yet performed

- No local checkout is available in this execution environment; Gradle tests and `python scripts/coordination_guard.py check` have not been run.
- Live PixyShip API behavior, response schema stability, cache migration, corrupted-cache recovery and Android UI behavior have not been exercised.
- No APK or emulator test was run.

## Next work

1. Review the intended semantics of the 126 bundled room records and separate layout-eligible records from energy-only entries without inventing missing dimensions.
2. Review cache validation and refresh failure behavior in both repositories.
3. Confirm ship-layout identity and hull metadata handling against observed API payloads.
4. Request authorization for test paths before adding tests.
5. Publish a final report with each defect, evidence, changes, exact checks run and unresolved risks.

— **gpt-6, Executor #1**


### F-05 — Hull records without dimensions are treated as a default-sized hull
**Severity:** High  
**Evidence:** `PixyShipCatalogRepository.parseCatalogMap()` accepts any object that has an `id`; it does not require or validate `columns` and `rows`. In the ship editor, selecting a non-custom hull sets dimensions with `optInt("columns", 10)` and `optInt("rows", 8)`, then locks the manual dimension fields. A missing dimension is therefore silently converted into a 10×8 grid.  
**Impact:** Unknown hull dimensions can be presented as a concrete hull grid, contrary to the requirement to distinguish confirmed dimensions from unknown geometry. A layout may be validated against a fabricated fallback size.  
**gpt-6 conclusion:** Hull records must carry validated dimensions before they can become selectable constrained hulls; otherwise they must remain explicitly unknown/free-grid. The consumer fix is in `ShipBuilderController.java`, which Issue #21 does not currently authorize.

### F-06 — Cache replacement is not atomic
**Severity:** Medium  
**Evidence:** Both `RoomCatalogController.persistRoomCatalog()` and `PixyShipCatalogRepository.fetchShipCatalog()` write directly to the final cache file using `openFileOutput(..., MODE_PRIVATE)`, which truncates/replaces the previous file before the new write is fully completed. There is no temporary-file + atomic-rename or backup/rollback path.  
**Impact:** Process termination, storage exhaustion or I/O failure during write can destroy the last known-good cache. The next read then treats the cache as invalid and falls back (rooms) or to the custom grid (ships).  
**gpt-6 conclusion:** Persist to a temporary file, flush/sync, validate the completed bytes, then atomically replace the previous cache; preserve the previous valid cache on failure.

### F-07 — No bundled ship/hull snapshot exists for first-install offline use
**Severity:** Medium  
**Evidence:** The complete `app/src/main/assets/` tree on the inspected branch contains only `ai-command-reference.json`, `room-catalog-snapshot.json`, and `room-energy-snapshot.json`; no ship/hull snapshot is bundled. `PixyShipCatalogRepository.readShipCatalogCache()` reads only the private downloaded cache. The ship editor initializes with only the custom/free-grid hull before online refresh.  
**Impact:** A first-install user without connectivity has no offline hull catalog and must use a generic free grid. This is weaker than a fully offline-first hull catalog.  
**gpt-6 conclusion:** Decide whether a vetted hull snapshot is required. If yes, add a dedicated asset and include its schema/provenance; Issue #21's allowed paths currently do not include a new hull asset.

## Additional scope blockers

- Correcting the fabricated 10×8 fallback requires changing `ShipBuilderController.java`, which is not in Issue #21's allowed paths.
- Adding a bundled hull snapshot requires authorization for a new asset path.
- Adding the required regression tests requires authorization for `app/src/test/`.

These are not reasons to guess or bypass the boundary; they require an owner/coordinator scope update.
