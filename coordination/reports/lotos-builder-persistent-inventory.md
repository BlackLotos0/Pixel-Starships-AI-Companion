# Persistent per-ship removed-room inventory
Base 32f74993a472aba6579cb99657c165e0697f2d11 (verified APK #432) on draft PR #40.

- Installed room dragged outside the hull or explicitly removed is retained as its full original JSON in layout-local inventory. Level, UUID, measured statistics, crew and battle parameters stay attached; the already saved exact AI layout/instance binding becomes applicable again on reinstallation in the same layout. Copying to another layout retains its safe layout-scope separation, not automatically copying old AI scripts.
- Inventory chooser displays removed room name/level/size without exposing internal IDs. A selected item is placed on an empty valid cell with the same UUID and parameters, preserving inventory on failure. Exact room cap, bounds, mask, overlap, and duplicate installed crew checked. No invented ownership stock for catalogue items.
- Undo/redo and draft/save/load include both installed rooms and inventory. Old snapshots missing inventory remain valid. Only installed rooms participate in battle; no automatic publication or main merge.
- Verified: full Java API35-compatible compile using ECJ, JUnit 112/112, CoreSelfTest, RecoverySelfTest, BattleContextContractTest, 11 Python Android smoke-helper tests, Python syntax, coordination guard and diff check. Tests cover copy/identity, limits, geometry and failure atomicity, duplicate crew, legacy data. Extended synthetic Android smoke tests real drop, undo, redo and reinstall identity; exact CI pending.
- Files ShipRoomInventory.java, ShipBuilderController.java, ShipRoomInventoryTest.java, .github/scripts/android-functional-smoke.py, this report.

## Follow-up after build 434
The actual APK compiled, signature and tests passed; the emulator test failed before the drag because the complete grid was not visible after overscroll. The test now adapts direction to visible grid/controls and uses smaller edge scrolls; no gesture assertions removed. Recheck entire workflow on successor commit.
