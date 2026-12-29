# Room catalog and ship layout data

## Room snapshot

The bundled `room-catalog-snapshot.json` is derived from a user-provided
Pixel Starships database archive. It is not an official or guaranteed complete
game catalog. The current snapshot contains 126 records; rows attributed to
`energy-snapshot.md` are energy/equipment references, not room-layout catalog
entries, and are excluded from the room picker. The source archive checksum
and snapshot schema version are attached to generated local row IDs. Those IDs
are snapshot-scoped identifiers, not in-game IDs.

The remaining snapshot entries retain their original source file and section
provenance. Repeated names remain distinct by their snapshot row identity.
Missing or malformed dimensions remain unknown: the planner blocks placement
when it cannot obtain positive dimensions and does not infer a footprint.

The separate `room-energy-snapshot.json` is partial and third-party sourced.
Repeated names/levels are retained as separate records; energy matching uses
exact room name and level. Unsupported or absent matches remain unknown and
make the displayed balance incomplete.

## Online refresh and cache behavior

The app can refresh room data from the
[PixyShip rooms API](https://pixyship.com/api/rooms) and ship data from its
ships API. PixyShip is a third-party source, not an official or independently
verified game-data source. API-provided room or hull dimensions are treated as
source-reported inputs and are not represented as official facts.

Room and ship caches use a versioned private-file envelope that records cache
schema version, catalog type, retrieval time, and the original source payload.
Legacy raw JSON caches are still readable; new successful refreshes write the
current envelope. Cache writes use `AtomicFile`, so an interrupted replacement
does not intentionally truncate the last known-good cache. Invalid or
unsupported cache envelopes are rejected and do not replace valid data.

Only ship records with an ID and explicit positive integer `columns` and
`rows` within the planner's supported range are selectable as constrained
hulls. Records lacking those fields are excluded rather than assigned a
default hull size. Valid masks are enforced only when their shape matches the
reported dimensions; otherwise the planner uses a visibly free rectangular
grid.

No bundled hull snapshot is included: the repository does not establish a
verified, versioned hull dataset suitable for redistribution. On a first
offline launch, the editor offers its configurable free planning grid. The
editor's default grid dimensions are UI defaults, not claims about a hull's
game geometry.

Saved ship layouts remain profile-scoped and keep their stored dimensions and
placements. If catalog dimensions are unavailable, legacy layout dimensions
are preserved rather than rewritten from an unknown catalog value. Layouts are
planning notes; the app does not import from or export to the game.

The editor is an independent implementation of a grid-based layout workflow.
It does not include Pixel Prestige source code or graphics.
