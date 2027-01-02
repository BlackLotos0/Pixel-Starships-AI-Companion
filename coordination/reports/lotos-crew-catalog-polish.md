# Catalog UI and portrait responsiveness
- Internal crew, collection, hull and room IDs hidden from ordinary catalogue labels/details; retain actual identity in data, selection, exports and reference logic. User-facing names and geometry/levels still shown.
- Official catalog refresh retains selection/filter by stable internal identity when entries remain available. 150ms search debounce, index bounds around adapter refresh.
- Portrait loader has one active worker and one queued request, cancels superseded futures, uses generation checks and recycles never-displayed stale bitmaps. Bounded crop pixels, official URL and no redirects, unique temporary cache files with atomic replacement. No assets fetched during this modification.
- Java API 35 source compilation and all 38 JVM app tests passed. Real rapid tap/rotation/network-offline UI behavior still requires emulator/phone verification.
