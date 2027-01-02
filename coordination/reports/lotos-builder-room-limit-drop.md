# Builder bug fixes reported on Jan 2
Base 727640ffd3b963d5e1234844c0e6640a3011b9bb (verified build 429), integration PR #40.

- Owner's confirmed one-room cap for Tactical Nuke Launcher enforced on placement and save, across levels and exact supported English/Russian aliases ТПУ/ТНЛ. Existing Hull 12 and known Hull 14 limits preserved. No guessed caps for other unknown room/hull pairs.
- Deliberate drag release outside visible grid or playable hull returns the installed room to the reusable room catalogue/inventory, updates placement count and persists the draft. Undo restores exact original placement and ID; ordinary inside-hull invalid moves are rejected without deletion. Tap, cancellation and pinch never return a room; actual release coordinate replaces stale preview. Visual cue while outside. There is not a separate stock-limited inventory model; the catalogue entry becomes usable again.
- Regression tests cover aliases, cross-level cap, freeing slot, mask/outside-view behavior, cancelling and inside drop. Android smoke seed exercises real gesture and Undo; CI result pending.
- Local tested: compile API35, 109 app JVM JUnit, CoreSelfTest, RecoverySelfTest, BattleContextContractTest, 11 Python smoke-helper tests; new Android smoke syntax checked, guard and diff clean. Android/phone behavior not yet claimed verified.
