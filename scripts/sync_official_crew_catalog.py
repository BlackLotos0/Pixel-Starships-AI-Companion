#!/usr/bin/env python3
"""Sync the official Pixel Starships character and collection catalogs.

Uses only the Python standard library. The app consumes the generated JSON offline;
this script is a developer/manual refresh tool and is not required at runtime.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_OUTPUT = ROOT / "app/src/main/assets/official-crew-catalog.json"
SETTINGS_PATH = "SettingService/GetLatestVersion3"
CHARACTER_PATH = "CharacterService/ListAllCharacterDesigns2"
COLLECTION_PATH = "CollectionService/ListAllCollectionDesigns"
DEVICE_TYPE = "DeviceTypeAndroid"
LANGUAGES = ("en", "ru")
MAX_RESPONSE_BYTES = 24 * 1024 * 1024

CHARACTER_FIELDS = {
    "id": "characterdesignid", "name": "characterdesignname",
    "description": "characterdesigndescription", "rarity": "rarity",
    "gender": "gendertype", "race": "racetype", "collectionId": "collectiondesignid",
    "minShipLevel": "minshiplevel", "hp": "hp", "pilot": "pilot",
    "attack": "attack", "fireResistance": "fireresistance", "repair": "repair",
    "weapon": "weapon", "science": "science", "engine": "engine", "research": "research",
    "level": "level", "maxLevel": "maxcharacterlevel", "finalHp": "finalhp",
    "finalPilot": "finalpilot", "finalAttack": "finalattack", "finalRepair": "finalrepair",
    "finalWeapon": "finalweapon", "finalScience": "finalscience", "finalEngine": "finalengine",
    "finalResearch": "finalresearch", "ability": "specialabilitytype",
    "abilityArgument": "specialabilityargument", "abilityFinalArgument": "specialabilityfinalargument",
    "equipmentMask": "equipmentmask", "flags": "flags", "tags": "tags",
    "trainingCapacity": "trainingcapacity", "maxCount": "maxcount",
    "rootCharacterDesignId": "rootcharacterdesignid", "progressionType": "progressiontype",
    "profileSpriteId": "profilespriteid", "runSpeed": "runspeed",
    "walkingSpeed": "walkingspeed", "boostValuesString": "boostvaluesstring",
}
PART_FIELDS = {
    "id": "characterpartid", "name": "characterpartname", "type": "characterparttype",
    "standardSpriteId": "standardspriteid", "actionSpriteId": "actionspriteid", "flags": "flags",
}
COLLECTION_FIELDS = {
    "id": "collectiondesignid", "name": "collectionname", "description": "collectiondescription",
    "type": "collectiontype", "minCombo": "mincombo", "maxCombo": "maxcombo",
    "enhancementType": "enhancementtype", "baseEnhancementValue": "baseenhancementvalue",
    "stepEnhancementValue": "stepenhancementvalue", "abilityName": "abilityname",
    "abilityIconSpriteId": "abilityiconspriteid", "argument": "argument",
    "baseChance": "basechance", "stepChance": "stepchance", "cooldownTime": "cooldowntime",
    "maxUse": "maxuse", "triggerType": "triggertype", "triggerArgument": "triggerargument",
    "triggerArgumentComparison": "triggerargumentcomparison", "flags": "flags",
    "iconSpriteId": "iconspriteid", "spriteId": "spriteid", "colorString": "colorstring",
    "metadata": "metadata", "stepCooldownTime": "stepcooldowntime", "stepMaxUse": "stepmaxuse",
}


class CatalogSyncError(RuntimeError):
    pass


def _attributes(element: ET.Element) -> dict[str, str]:
    return {key.lower(): value for key, value in element.attrib.items()}


def _parse_xml(payload: bytes, label: str) -> ET.Element:
    try:
        root = ET.fromstring(payload)
    except ET.ParseError as error:
        raise CatalogSyncError(f"{label}: invalid XML response: {error}") from error
    for element in root.iter():
        attrs = _attributes(element)
        if attrs.get("errormessage"):
            raise CatalogSyncError(f"{label}: API error: {attrs['errormessage']}")
    return root


def parse_settings(payload: bytes) -> dict[str, str]:
    root = _parse_xml(payload, "settings")
    for element in root.iter():
        if element.tag.lower() == "setting":
            values = _attributes(element)
            required = ("productionserver", "characterdesignversion", "collectiondesignversion")
            missing = [key for key in required if not values.get(key)]
            if missing:
                raise CatalogSyncError("Settings response is missing: " + ", ".join(missing))
            return values
    raise CatalogSyncError("Settings response does not contain a Setting element")


def parse_character_designs(payload: bytes) -> list[dict]:
    root = _parse_xml(payload, "character designs")
    records = []
    for element in root.iter():
        if element.tag.lower() != "characterdesign":
            continue
        attrs = _attributes(element)
        row = {field: attrs.get(source) for field, source in CHARACTER_FIELDS.items()}
        row["parts"] = [
            {field: _attributes(part).get(source) for field, source in PART_FIELDS.items()}
            for part in element.iter() if part is not element and part.tag.lower() == "characterpart"
        ]
        records.append(row)
    return records


def parse_collection_designs(payload: bytes) -> list[dict]:
    root = _parse_xml(payload, "collection designs")
    records = []
    for element in root.iter():
        if element.tag.lower() != "collectiondesign":
            continue
        attrs = _attributes(element)
        records.append({field: attrs.get(source) for field, source in COLLECTION_FIELDS.items()})
    return records


def _merge_localized_rows(english: list[dict], russian: list[dict], kind: str) -> list[dict]:
    en_by_id = {row.get("id"): row for row in english}
    ru_by_id = {row.get("id"): row for row in russian}
    if None in en_by_id or None in ru_by_id:
        raise CatalogSyncError(f"{kind}: a record has no ID")
    if len(en_by_id) != len(english) or len(ru_by_id) != len(russian):
        raise CatalogSyncError(f"{kind}: duplicate IDs in API response")
    if set(en_by_id) != set(ru_by_id):
        missing_ru = sorted(set(en_by_id) - set(ru_by_id))[:10]
        missing_en = sorted(set(ru_by_id) - set(en_by_id))[:10]
        raise CatalogSyncError(f"{kind}: language responses have different IDs; missing ru={missing_ru}, missing en={missing_en}")

    merged = []
    for row in english:
        item = dict(row)
        item["nameEn"] = item.pop("name", None)
        item["descriptionEn"] = item.pop("description", None)
        localized = ru_by_id[item["id"]]
        item["nameRu"] = localized.get("name")
        item["descriptionRu"] = localized.get("description")
        if kind == "collections":
            item["abilityNameRu"] = localized.get("abilityName")
        merged.append(item)
    return merged


def _validate_host(server: str) -> str:
    server = server.strip().lower().rstrip("/")
    if server not in {"api.pixelstarships.com", "api2.pixelstarships.com"}:
        raise CatalogSyncError(f"Refusing unexpected production server host: {server!r}")
    return server


def _fetch(url: str, timeout: int) -> bytes:
    request = urllib.request.Request(url, headers={
        "User-Agent": "PixelStarshipsAICompanion-catalog-sync/1.0",
        "Accept": "application/xml,text/xml;q=0.9,*/*;q=0.5",
    })
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            if response.status != 200:
                raise CatalogSyncError(f"HTTP {response.status} while requesting {url}")
            payload = response.read(MAX_RESPONSE_BYTES + 1)
    except (urllib.error.URLError, TimeoutError) as error:
        raise CatalogSyncError(f"Request failed for {url}: {error}") from error
    if len(payload) > MAX_RESPONSE_BYTES:
        raise CatalogSyncError(f"Response exceeded {MAX_RESPONSE_BYTES} bytes: {url}")
    return payload


def _url(server: str, path: str, params: dict[str, str]) -> str:
    return f"https://{server}/{path}?{urllib.parse.urlencode(params)}"


def _require_rows(rows: list[dict], label: str) -> None:
    if not rows:
        raise CatalogSyncError(f"{label}: API returned no records")
    ids = [row.get("id") for row in rows]
    if any(not value for value in ids) or len(ids) != len(set(ids)):
        raise CatalogSyncError(f"{label}: IDs are missing or duplicated")


def build_snapshot(timeout: int = 30) -> dict:
    settings_url = _url("api.pixelstarships.com", SETTINGS_PATH, {
        "deviceType": DEVICE_TYPE, "languageKey": "en",
    })
    settings = parse_settings(_fetch(settings_url, timeout))
    server = _validate_host(settings["productionserver"])
    character_version = int(settings["characterdesignversion"])
    collection_version = int(settings["collectiondesignversion"])
    settings_version = int(settings.get("serversettingversion", "0"))
    if character_version <= 0 or collection_version <= 0:
        raise CatalogSyncError("Settings response contains invalid catalog versions")

    client_time = datetime.now(timezone.utc).replace(microsecond=0).strftime("%Y-%m-%dT%H:%M:%S")
    common = {"clientDateTime": client_time}
    urls = {}
    character_rows = {}
    collection_rows = {}
    for language in LANGUAGES:
        character_url = _url(server, CHARACTER_PATH, {
            **common, "designVersion": str(character_version), "languageKey": language,
        })
        collection_url = _url(server, COLLECTION_PATH, {
            **common, "designVersion": str(collection_version), "languageKey": language,
        })
        urls[f"characters_{language}"] = character_url
        urls[f"collections_{language}"] = collection_url
        character_rows[language] = parse_character_designs(_fetch(character_url, timeout))
        collection_rows[language] = parse_collection_designs(_fetch(collection_url, timeout))
        _require_rows(character_rows[language], f"characters/{language}")
        _require_rows(collection_rows[language], f"collections/{language}")

    characters = _merge_localized_rows(character_rows["en"], character_rows["ru"], "characters")
    collections = _merge_localized_rows(collection_rows["en"], collection_rows["ru"], "collections")
    collection_ids = {row["id"] for row in collections}
    unresolved = sorted({row.get("collectionId") for row in characters
                         if row.get("collectionId") not in (None, "", "0") and row.get("collectionId") not in collection_ids})
    if unresolved:
        raise CatalogSyncError(f"Character records reference unknown collections: {unresolved[:20]}")

    retrieved = datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")
    metadata = {
        "schemaVersion": "1.0",
        "game": "PSS1",
        "source": "Official Pixel Starships API",
        "sourceUrl": urls["characters_en"],
        "settingsUrl": settings_url,
        "sourceUrls": {"settings": settings_url, **urls},
        "productionServer": server,
        "settingsVersion": settings_version,
        "characterDesignVersion": character_version,
        "collectionDesignVersion": collection_version,
        "languageKeys": list(LANGUAGES),
        "retrievedAt": retrieved,
        "recordCount": len(characters),
        "collectionRecordCount": len(collections),
        "localizedCharacterCount": sum(bool(row.get("nameRu")) for row in characters),
        "localizedCollectionCount": sum(bool(row.get("nameRu")) for row in collections),
        "notes": "Unfiltered official CharacterDesigns and CollectionDesigns responses. No assumptions about recruitability or gameplay semantics; optional API fields may be null.",
    }
    snapshot = {"metadata": metadata, "characters": characters, "collections": collections}
    validate_snapshot(snapshot)
    return snapshot


def _number(value: str | None, label: str) -> Decimal:
    try:
        result = Decimal(str(value))
    except (InvalidOperation, TypeError, ValueError) as error:
        raise CatalogSyncError(f"{label} is not numeric: {value!r}") from error
    if not result.is_finite() or result < 0:
        raise CatalogSyncError(f"{label} must be finite and non-negative: {value!r}")
    return result


def validate_snapshot(snapshot: dict) -> None:
    metadata = snapshot.get("metadata")
    characters = snapshot.get("characters")
    collections = snapshot.get("collections")
    if not isinstance(metadata, dict) or metadata.get("game") != "PSS1":
        raise CatalogSyncError("Snapshot metadata must identify PSS1")
    if metadata.get("source") != "Official Pixel Starships API":
        raise CatalogSyncError("Snapshot source must be the official Pixel Starships API")
    if not isinstance(characters, list) or not characters or not isinstance(collections, list) or not collections:
        raise CatalogSyncError("Snapshot must contain characters and collections")
    if metadata.get("recordCount") != len(characters) or metadata.get("collectionRecordCount") != len(collections):
        raise CatalogSyncError("Snapshot metadata counts do not match the data")

    collection_ids = set()
    for collection in collections:
        identifier = collection.get("id")
        if not identifier or identifier in collection_ids:
            raise CatalogSyncError(f"Collection ID is missing or duplicated: {identifier!r}")
        collection_ids.add(identifier)
        for field in ("nameEn", "nameRu", "descriptionEn", "descriptionRu"):
            if not isinstance(collection.get(field), str) or not collection[field].strip():
                raise CatalogSyncError(f"Collection {identifier} is missing {field}")
        for field in ("minCombo", "maxCombo", "baseChance", "stepChance"):
            _number(collection.get(field), f"Collection {identifier}.{field}")

    character_ids = set()
    for character in characters:
        identifier = character.get("id")
        if not identifier or identifier in character_ids:
            raise CatalogSyncError(f"Character ID is missing or duplicated: {identifier!r}")
        character_ids.add(identifier)
        for field in ("nameEn", "nameRu", "descriptionEn", "descriptionRu", "rarity", "ability"):
            if not isinstance(character.get(field), str) or not character[field].strip():
                raise CatalogSyncError(f"Character {identifier} is missing {field}")
        collection_id = character.get("collectionId")
        if collection_id not in (None, "", "0") and collection_id not in collection_ids:
            raise CatalogSyncError(f"Character {identifier} references missing collection {collection_id}")
        for field in ("hp", "pilot", "attack", "repair", "weapon", "science", "engine", "research",
                      "finalHp", "finalPilot", "finalAttack", "finalRepair", "finalWeapon", "finalScience",
                      "finalEngine", "finalResearch", "maxLevel"):
            _number(character.get(field), f"Character {identifier}.{field}")
        parts = character.get("parts")
        if not isinstance(parts, list) or not parts:
            raise CatalogSyncError(f"Character {identifier} has no sprite parts")
        for part in parts:
            for field in ("id", "name", "type"):
                if not isinstance(part.get(field), str) or not part[field].strip():
                    raise CatalogSyncError(f"Character {identifier} has a sprite part missing {field}")


def write_snapshot(snapshot: dict, output: Path) -> None:
    output.parent.mkdir(parents=True, exist_ok=True)
    handle, temp_name = tempfile.mkstemp(prefix=output.name + ".", suffix=".tmp", dir=output.parent)
    try:
        with os.fdopen(handle, "w", encoding="utf-8", newline="\n") as stream:
            json.dump(snapshot, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
        os.replace(temp_name, output)
    except Exception:
        try:
            os.unlink(temp_name)
        except OSError:
            pass
        raise


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--timeout", type=int, default=30)
    parser.add_argument("--check", action="store_true", help="Fetch the official catalog and compare without writing")
    args = parser.parse_args(argv)
    try:
        snapshot = build_snapshot(args.timeout)
        if args.check:
            if not args.output.is_file():
                raise CatalogSyncError(f"No local snapshot exists at {args.output}")
            current = json.loads(args.output.read_text(encoding="utf-8"))
            same = (current.get("characters") == snapshot["characters"]
                    and current.get("collections") == snapshot["collections"]
                    and current.get("metadata", {}).get("characterDesignVersion") == snapshot["metadata"]["characterDesignVersion"]
                    and current.get("metadata", {}).get("collectionDesignVersion") == snapshot["metadata"]["collectionDesignVersion"])
            if not same:
                print("Official crew catalog update available.", file=sys.stderr)
                return 1
            print("Official crew catalog is up to date.")
            return 0
        write_snapshot(snapshot, args.output)
    except (CatalogSyncError, OSError, json.JSONDecodeError) as error:
        print(f"Crew catalog sync failed: {error}", file=sys.stderr)
        return 1
    metadata = snapshot["metadata"]
    print(f"Synced {metadata['recordCount']} character designs and {metadata['collectionRecordCount']} collections "
          f"(character version {metadata['characterDesignVersion']}, collection version {metadata['collectionDesignVersion']}).")
    print(f"Saved to {args.output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
