# Official crew and collection catalog

## Source and snapshot

The bundled `app/src/main/assets/official-crew-catalog.json` is a snapshot of the official Pixel Starships production API, not a manually assembled or third-party character list.

- API server discovered through `SettingService/GetLatestVersion3` for Android.
- Character designs: `CharacterService/ListAllCharacterDesigns2`.
- Collection definitions: `CollectionService/ListAllCollectionDesigns`.
- Both `languageKey=en` and `languageKey=ru` are fetched and joined by the official numeric design ID.
- Snapshot versions: `CharacterDesignVersion=1377`, `CollectionDesignVersion=573`, `SpriteVersion=6446`, `FileVersion=2979`, `ServerSettingVersion=3307856`.
- Snapshot coverage: 557 character designs and 34 collection designs.

The JSON keeps the original API field values as strings or nulls, including base and final stats, rarity, race, gender, ability type and arguments, collection IDs, profile sprite IDs, and the three character-part records. English and Russian names/descriptions are stored separately. Collection IDs other than `0` resolve to a collection definition in the snapshot. The snapshot also resolves the 3,645 sprite IDs referenced by the character designs to 2,061 official image files, with crop coordinates and AWS filenames.

## Interpretation boundaries

This is the complete unfiltered `CharacterDesigns` response from the API version recorded in metadata. It is not a list of only currently recruitable crew; the app must not infer recruitability from presence in this endpoint. Duplicate names are retained and must be distinguished by numeric `CharacterDesignId`.

The API's base/final stats and ability parameters are source data. They do not by themselves define how a crew member's stats scale at every level, how two crew members combine in a room, or how collection effects interact in battle. Those calculations require separately verified game mechanics. No win-rate or battle outcome is inferred from these fields alone.

Sprite IDs are joined to the official `FileService/ListSprites2` and `FileService/ListFiles4` catalogs. The snapshot stores each referenced sprite's image-file ID, crop rectangle (`x`, `y`, `width`, `height`), AWS filename, and verified HTTPS image URL. The official CharacterInfo page uses the same `pixelstarships.s3.amazonaws.com` image host and exposes the sprite crop attributes. The Android crew detail view uses the stored URL and crop metadata to load official head/body/leg sprites on demand. Sprite sheets are cached in app-private storage after the first successful download, so previously viewed portraits remain available offline. Filenames are never guessed from character IDs.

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
4. Resolves referenced sprite IDs to file metadata and image-sheet URLs.
5. Writes the asset atomically, so a failed download cannot leave a partial catalog.

`--check` fetches the current official catalog and compares it with the local snapshot without writing:

```bash
python3 scripts/sync_official_crew_catalog.py --check
```

The offline validator checks IDs, bilingual fields, stats, sprite-part records, collection links, API provenance, and snapshot metadata. Unit tests exercise XML parsing, localization joins, and invalid-reference rejection. CI runs these checks without depending on the live game API.

## Android integration

The Android app loads the bundled snapshot through CrewCatalogRepository, validates the design/collection/sprite/file references, and prefers a valid app-private cached snapshot when one exists. CrewCatalogController provides search by ID/name/description, rarity and collection filters, sorting by an official final stat, character details, and comparison of two selected crew members. The displayed pair total is explicitly labelled as arithmetic over API values; it is not converted into room speed, battle damage, or win probability.

The former manual-rating Monte Carlo UI and its synthetic crew-rating core classes have been removed. The current crew screen uses official catalog records only.

## Automatic in-app updates

On app open, the Android controller checks the official settings endpoint at most once per 24 hours. If character, collection, sprite, or file versions differ from the current local snapshot, it downloads the matching English/Russian design endpoints and the referenced sprite/file metadata. The result is parsed and validated against all ID references before it is atomically written to app-private storage. The manual update button bypasses the 24-hour check interval. On network or validation failure, the last valid cached or bundled catalog remains active. The check runs when the app opens; it is not a scheduled job while the app is closed.
