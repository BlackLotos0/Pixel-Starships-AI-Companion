# Initial crew placement linked to repair
Base dfbc123ccbcbbcf3b9837a4c7e1753771a37ceb5, draft integration PR #40.

- Individual crew instances have optional user-entered actual Repair, persisted with their existing identity and AI rows. Existing profiles remain compatible; no base catalogue value is assumed to equal the trained value.
- Room settings permit choosing available roster members. Snapshot records the selected members and their measured stats, so replay uses the original inputs even if a roster is edited later. An explicit empty assignment is distinct from legacy manual stats. Select manual Repair to switch back.
- The mapper rejects duplicate IDs across rooms, invalid or unknown stats, rather than double-counting or falling back to possibly stale manual data. Existing repair engine sums stats, uses only explicit HP/tick coefficient and skips repair if combat is underway or hostile status is unknown.
- No movement, combat, ability, or full crew AI execution is claimed. Selected crew are initial stationary observations; future movement/assignment timeline is not simulated. Room capacity and true repair rate are not inferred.
- Exact files: CrewAiStore, CrewAiWorkbench, ShipBuilderController (room dialog only), BattleSnapshotMapper, CrewRoomPlacement, CrewRoomPlacementTest, this report.
- Verified locally: API35-compatible Java compile; CoreSelfTest, RecoverySelfTest, BattleContextContractTest; 100 app JVM JUnit tests; 11 Python smoke-helper tests; guard and diff check. Android CI pending; phone/game not tested.
