# AI analyzer: checks and limits

The bundled AI reference contains 610 condition entries and 96 action entries. C001/A001-style codes are local catalogue indexes, not Pixel Starships runtime IDs. The source snapshot preserves provenance and marks semantics that have not been independently verified.

## Static checks

- Empty rows, malformed rules, unknown local condition/action codes, and scripts above the known 50-row limit.
- Saved labels that no longer match the current catalogue entry for the same stable local code.
- Exact duplicate condition/action pairs.
- Repeated conditions with different actions. This is reported as an observation, not a proven conflict; row order is preserved.
- Research prerequisites exactly as recorded in the catalogue. The app does not infer whether the player's account has unlocked them.
- Catalogue labels beginning with Skip Next: the following row is shown as a possible sequence interaction, never as a confirmed skipped action.
- Battle history for the exact saved script key, with enough samples to avoid highlighting very small counts. Historical correlation is not presented as causation.

## Explicit limits

The analyzer is a static catalogue/reference checker. It does not emulate the PSS1 runtime, prove that an action executes, calculate room energy or cooldown behavior, infer actual priority/tick scheduling, or predict battle outcomes. Repeated conditions/actions alone do not establish a cycle. Cycle and control-flow analysis remains unavailable until the project has verified transition semantics and evidence-backed execution rules.

Descriptions and action labels are not treated as proof of runtime compatibility. User observations, official game data, third-party catalogue text, and simulation-only results must remain separately attributed.
