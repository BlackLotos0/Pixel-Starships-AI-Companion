# Official crew and collection catalog

## Source and snapshot

The bundled `app/src/main/assets/official-crew-catalog.json` is a snapshot of the official Pixel Starships production API, not a manually assembled or third-party character list.

- API server discovered through `SettingService/GetLatestVersion3` for Android.
- Character designs: `CharacterService/ListAllCharacterDesigns2`.
- Collection definitions: `CollectionService/ListAllCollectionDesigns`.
- Both `languageKey=en` and `languageKey=ru` are fetched and joined by the official numeric design ID.
- Snapshot versions: `CharacterDesignVersion=1377`, `CollectionDesignVersion=573`, `ServerSettingVersion=3307856`.
- Snapshot coverage: 557 character designs and 34 collection designs.

The JSON keeps the original API field values as strings or nulls, including base and final stats, rarity, race, gender, ability type and arguments, collection IDs, profile sprite IDs, and the three character-part records. English and Russian names/descriptions are stored separately. Collection IDs other than `0` resolve to a collection definition in the snapshot.

## Interpretation boundaries

This is the complete unfiltered `CharacterDesigns` response from the API version recorded in metadata. It is not a list of only currently recruitable crew; the app must not infer recruitability from presence in this endpoint. Duplicate names are retained and must be distinguished by numeric `CharacterDesignId`.

The API's base/final stats and ability parameters are source data. They do not by themselves define how a crew member's stats scale at every level, how two crew members combine in a room, or how collection effects interact in battle. Those calculations require separately verified game mechanics. No win-rate or battle outcome is inferred from these fields alone.

Sprite and part IDs are included, but they are identifiers, not image URLs. The app must resolve images through a verified official asset path rather than constructing URLs from IDs.

## Updating the snapshot

Run from the repository root:

```bash
python3 scripts/sync_official_crew_catalog.py
python3 scripts/validate_official_crew_catalog.py
```

The sync script:

1. Reads current production server and design versions from the official settings endpoint.
2. Downloads English and Russian character/collection data over HTTPS.
3. Joins localized rows by numeric IDs and verifies collection references.
4. Writes the asset atomically, so a failed download cannot leave a partial catalog.

`--check` fetches the current official catalog and compares it with the local snapshot without writing:

```bash
python3 scripts/sync_official_crew_catalog.py --check
```

The offline validator checks IDs, bilingual fields, stats, sprite-part records, collection links, API provenance, and snapshot metadata. Unit tests exercise XML parsing, localization joins, and invalid-reference rejection. CI runs these checks without depending on the live game API.
