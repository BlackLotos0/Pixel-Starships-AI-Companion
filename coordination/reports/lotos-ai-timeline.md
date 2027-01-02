# AI search: time-dependent assumptions and resilience ranking

- Added a two-phase A→B schedule with a user-defined split tick. The simulated row pointer is continuous and does not restart at phase boundaries. Legacy independent scenarios remain available.
- Exact prefix visit subtraction computes phase counts in O(rows × phases) rather than per tick. Results show the separate phase scores, overall mean, and worst-phase score; optional maximin ranks by worst phase first.
- Refuses mixed room/level contexts in a single circular scheduler; the user can split them into separate scenarios. Unknown context and compatibility are still not verified by this feature.
- Regression compared all retained best-by-length variants against tick-wise reference for 300 phase splits; explicit ordering, risk-vs-average, invalid split and legacy permutation tests passed. API35 Java compile, CoreSelfTest, RecoverySelfTest, BattleContextContractTest and 41 Android JVM JUnit tests passed. 20 maximum-size legacy searches took 20.9 ms on cloud JVM (not a phone benchmark).
- No game physics, verified combat outcome, or actual device UI testing is claimed. Android packaging/launch is pending new-head CI.
