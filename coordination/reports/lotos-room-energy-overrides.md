# Exact per-instance room energy inputs
Base: 5d0846b4d77dbf3c57e7a86413c380b17ca6f048; integration PR #40 only.

- Room settings accept measured maximum consumption or intact reactor generation alongside requested Power. Selecting catalogue removes the override. The value is scoped to room name, level and the existing placement JSON, not written into the global catalogue.
- BattleSnapshotMapper rejects malformed or stale override data, or a role contradicting an exact catalogue record. Unknown data remains unknown. Manual entries are not automatically verified.
- ShipAiPlanner consumes the same override; individual values contribute to the budget, mixed same-name/level groups have unknown uniform capacity rather than assuming one value.
- Input bounds are 0–50 per field, NOT a restriction on combined demand. The coordinator still handles aggregate demand above available generation.
- Tests: API35-compatible ECJ Java compile; CoreSelfTest, RecoverySelfTest, BattleContextContractTest; all 97 Android JVM JUnit tests; 11 Android smoke-helper Python tests; coordination guard and diff check. Android emulator/real phone verification pending CI; catalogue coverage and exact gameplay rates remain limited.
- Changed files: RoomEnergyEvidence.java, BattleSnapshotMapper.java, ShipBuilderController.java (room-settings fields only), ShipAiPlanner.java (inspect only), RoomEnergyEvidenceTest.java, this report. No merge, no public release.
