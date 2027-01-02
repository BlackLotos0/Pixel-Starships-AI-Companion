# AI command catalog provenance

The bundled reference contains **610 Conditions and 96 Actions** from two separately labelled sources. It is an offline reference, not an official or guaranteed-complete game database.

## Conditions

- The source is a user-provided DOCX extraction.
- Russian condition descriptions preserve the source text and may contain translation errors.
- Local codes `C001` through `C610` are row-order reference indexes. They are not claimed to be identifiers used by the game client.

## Actions

- The source DOCX supplies action names and required-research labels, but no description column.
- The optional English action interpretations in the JSON are separately sourced from the third-party Pixel Prestige AI list (`https://pixel-prestige.com/AI-list.php`) and marked `THIRD_PARTY_CATALOGUE`, with a review date. They are not DOCX source descriptions or verified game-runtime semantics.
- Local codes `A001` through `A096` are row-order reference indexes, not game IDs.

## Evidence boundary

All 706 entries currently have `semantics_verified: false`. A catalogue entry, research label, translation, or third-party description does not establish that a command is available, compatible, or behaves as described in the current game version. The app may use these entries to build and structurally inspect scripts, but it must not present inferred behavior as confirmed.

The matching method preserves row order within each source command section; duplicate names and placeholders are intentionally retained. The UI therefore hides internal codes but disambiguates duplicate display names without dropping entries.

## Automated checks

`scripts/validate_ai_catalog.py` runs in Android CI. It checks the declared and actual counts, code format and contiguous row-order mapping, duplicate IDs, required provenance fields, third-party action-description labels, and unique user-facing labels after UI disambiguation. These checks validate data structure and provenance, **not** the truth of game mechanics.

Names and game data remain the property of SavySoda and their respective owners.
