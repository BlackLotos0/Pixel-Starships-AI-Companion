# AI catalogue and optimizer preparation latency

- Build a per-operation authoritative code index, with duplicate-code rejection and unchanged unique-name fallback; preserve research and name validation. OCR import still parses bounded JSON and cannot import trust or context.
- Generate recombinations directly from already validated condition/action fields; no repeated serialization, full catalogue scan, or research snapshot for every pair. Preserve input order, original pairs, 50-candidate cap and context rejection. Mixed context is detected before generating variants.
- Ordered LCS comparison now computes canonical row keys once, avoiding repeated JSON/string operations in the dynamic programming matrix. Unidentified rows remain unmatched.
- New tests: duplicate ID, pool ordering/deduplication/context/metadata, 50-candidate cap and name fallback. API35 compile, 44 app JUnit tests, CoreSelfTest, RecoverySelfTest, BattleContextContractTest and diff check passed.
- Warm cloud JVM, synthetic 610/96 catalogue, seven batches of 30 runs after 40 warmups: median import of 50 rows 0.534→0.159 ms; 200×200 ordered comparison 2.855→0.411 ms; previous pool reconstruction for 10 offered rows→50 candidates 0.752→0.157 ms. Checksums unchanged. These are component timings, not physical phone startup or UI benchmarks.
- No new asserted game mechanics. Android packaging/launch awaits new-head CI.
