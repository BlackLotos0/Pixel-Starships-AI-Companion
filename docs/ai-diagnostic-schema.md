# AI analyzer diagnostic schema

AiScriptAnalysisService.AnalysisReport.toJson() emits a versioned JSON object. The schema is intended for reports and integrations; localized message text is supplementary and must not be used as a machine identifier.

## Top-level fields

- schema_version: currently 1.
- catalog: condition_count and action_count from the loaded PSS1 local catalogue.
- rules: ordered rule rows with 1-based line_number, present, condition/action codes, saved labels, and per-side catalogue provenance. Each side includes a catalog_match flag; when resolved, it also includes catalogue names and descriptions, required research, semantics_verified, source, and description-source class/URL. Missing rows are represented with present=false.
- diagnostics: ordered diagnostic rows.
- diagnostic_counts: counts of errors, warnings, and information.
- scope: the exact profile, ordered script_key, and selected_crew_ids used for analysis.
- history: profile/script/crew-scoped outcome counts and excluded legacy or malformed records.

## Diagnostic row

Each row contains:

- code: stable machine-readable identifier.
- severity: error, warning, or info.
- line_number: 1-based AI script line; 0 means the finding applies to the whole script.
- message: Russian display text. It may change without changing the diagnostic code.

## Diagnostic codes

| Code | Severity | Meaning |
|---|---|---|
| EMPTY_SCRIPT | info | No rules were supplied. |
| SCRIPT_LIMIT_EXCEEDED | error | More than 50 rows were supplied. |
| INVALID_RULE | error | A row is missing or malformed. |
| UNKNOWN_CONDITION | error | Condition code is absent from the local catalogue. |
| UNKNOWN_ACTION | error | Action code is absent from the local catalogue. |
| RESEARCH_METADATA | info | The catalogue lists a research prerequisite; player research is not checked. |
| RULE_REFERENCE | info | A valid local condition/action pair was resolved. |
| STALE_SAVED_NAME | warning | Saved display text differs from the current catalogue; code lookup remains authoritative. |
| DUPLICATE_RULE_PAIR | warning | The exact condition/action pair appears more than once; this is not proof of a runtime error. |
| REPEATED_CONDITION | info | A condition appears with another action; game priority and runtime behavior are not inferred. |
| SKIP_NEXT_ADJACENT_RULE | info | A catalogue action name suggests a relationship with the next row; execution is not proven. |
| SKIP_NEXT_AT_END | warning | A Skip Next-named action is the final row. |
| CATALOG_SUMMARY | info | Reports the local catalogue size and clarifies that C/A codes are local indexes, not game IDs. |
| UNVERIFIED_SEMANTICS | warning | At least one used catalogue entry lacks verified runtime semantics. |
| CONTROL_FLOW_UNVERIFIED | info | No verified control-flow model is available to prove cycles or transitions. |
| LOSS_HISTORY_EXCEEDS_WINS | warning | At least five scoped outcomes exist and losses exceed wins; this is observational, not causal. |

## History scope

History is matched by the exact ordered C/A script key and active ship profile. Null or malformed rows are represented by an explicit <null-row> marker in the script key so they cannot collide with a shorter script. When a condition/action code is blank, the normalized saved label is included as a length-prefixed fallback; non-empty catalogue codes remain authoritative. If exactly two crew IDs are selected, the statistics are further filtered to that unordered pair.

Records without a saved profile, without a valid pair of official crew IDs, or without a boolean won value are excluded from win/loss counts and reported separately. They are never silently assigned to the current profile or treated as losses.

## Interpretation limits

- C/A codes are local catalogue indexes, not Pixel Starships runtime IDs.
- Research names are catalogue metadata; the app does not inspect the player's research state.
- The analyzer does not emulate AI execution, infer undocumented command priority, prove cycles, or claim runtime compatibility.
- Skip Next adjacency is a catalogue-name-based observation only.
