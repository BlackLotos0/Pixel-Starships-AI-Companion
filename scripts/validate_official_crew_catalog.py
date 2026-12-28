#!/usr/bin/env python3
"""Offline structural/provenance checks for the official PSS1 crew snapshot."""
from __future__ import annotations

import json
import sys
from datetime import datetime
from decimal import Decimal, InvalidOperation
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "app/src/main/assets/official-crew-catalog.json"


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def numeric(value, label: str) -> None:
    try:
        number = Decimal(str(value))
    except (InvalidOperation, TypeError, ValueError) as error:
        raise ValueError(f"{label} is not numeric: {value!r}") from error
    require(number.is_finite() and number >= 0, f"{label} must be finite and non-negative")


def validate(path: Path = CATALOG) -> tuple[int, int]:
    obj = json.loads(path.read_text(encoding="utf-8"))
    meta = obj.get("metadata", {})
    characters = obj.get("characters")
    collections = obj.get("collections")
    require(meta.get("schemaVersion") == "1.0", "Unexpected snapshot schemaVersion")
    require(meta.get("game") == "PSS1", "Snapshot must identify PSS1")
    require(meta.get("source") == "Official Pixel Starships API", "Crew source must be the official API")
    require(meta.get("productionServer") in {"api.pixelstarships.com", "api2.pixelstarships.com"},
            "Unexpected production API host")
    require(meta.get("languageKeys") == ["en", "ru"], "Snapshot must contain English and Russian localization")
    for field in ("characterDesignVersion", "collectionDesignVersion", "settingsVersion", "spriteVersion", "fileVersion"):
        require(isinstance(meta.get(field), int) and meta[field] > 0, f"Missing valid {field}")
    try:
        datetime.fromisoformat(meta["retrievedAt"].replace("Z", "+00:00"))
    except (KeyError, ValueError) as error:
        raise ValueError("retrievedAt must be an ISO-8601 timestamp") from error
    require(isinstance(characters, list) and characters, "No character designs in snapshot")
    require(isinstance(collections, list) and collections, "No collection designs in snapshot")
    require(meta.get("recordCount") == len(characters), "Character count metadata mismatch")
    require(meta.get("collectionRecordCount") == len(collections), "Collection count metadata mismatch")
    require(meta.get("localizedCharacterCount") == sum(bool(x.get("nameRu")) for x in characters),
            "Localized character count metadata mismatch")
    require(meta.get("localizedCollectionCount") == sum(bool(x.get("nameRu")) for x in collections),
            "Localized collection count metadata mismatch")
    urls = meta.get("sourceUrls", {})
    require(set(urls) == {"settings", "characters_en", "characters_ru", "collections_en", "collections_ru", "sprites_en", "files_en"},
            "Source URL set is incomplete")
    require(meta.get("sourceUrl") == urls.get("characters_en"),
            "sourceUrl must point to the English official character-design endpoint")
    require(meta.get("settingsUrl") == urls.get("settings"),
            "settingsUrl must match the official settings endpoint")
    require(meta.get("imageBaseUrl") == "https://pixelstarships.s3.amazonaws.com/",
            "Image base URL must match the official profile page's S3 asset host")
    sprites = obj.get("sprites")
    files = obj.get("files")
    require(isinstance(sprites, list) and sprites, "Sprite metadata is missing")
    require(isinstance(files, list) and files, "Image file metadata is missing")
    require(meta.get("referencedSpriteCount") == len(sprites), "Referenced sprite count mismatch")
    require(meta.get("referencedFileCount") == len(files), "Referenced file count mismatch")
    require(meta.get("spriteRecordCount", 0) >= len(sprites), "Referenced sprites exceed source sprite catalog")
    require(meta.get("fileRecordCount", 0) >= len(files), "Referenced files exceed source file catalog")
    for name, url in urls.items():
        require(url.startswith("https://api.pixelstarships.com/"), f"{name} is not from the official API host")

    collection_ids = set()
    for collection in collections:
        cid = collection.get("id")
        require(isinstance(cid, str) and cid.isdigit() and int(cid) > 0, f"Invalid collection ID: {cid!r}")
        require(cid not in collection_ids, f"Duplicate collection ID: {cid}")
        collection_ids.add(cid)
        for field in ("nameEn", "nameRu", "descriptionEn", "descriptionRu", "type", "enhancementType"):
            require(isinstance(collection.get(field), str) and collection[field].strip(),
                    f"Collection {cid} missing {field}")
        for field in ("minCombo", "maxCombo", "baseChance", "stepChance", "cooldownTime"):
            numeric(collection.get(field), f"Collection {cid}.{field}")

    file_by_id = {row.get("id"): row for row in files}
    sprite_by_id = {row.get("id"): row for row in sprites}
    require(len(file_by_id) == len(files) and len(sprite_by_id) == len(sprites), "Duplicate sprite/file IDs")
    for file_id, file in file_by_id.items():
        require(isinstance(file_id, str) and file_id.isdigit(), f"Invalid file ID: {file_id!r}")
        require(isinstance(file.get("awsFilename"), str) and file["awsFilename"].strip(),
                f"File {file_id} missing awsFilename")
        require(isinstance(file.get("filename"), str) and file["filename"].strip(),
                f"File {file_id} missing filename")
        numeric(file.get("size"), f"File {file_id}.size")
    for sprite_id, sprite in sprite_by_id.items():
        require(isinstance(sprite_id, str) and sprite_id.isdigit(), f"Invalid sprite ID: {sprite_id!r}")
        require(sprite.get("imageFileId") in file_by_id, f"Sprite {sprite_id} references missing image file")
        for field in ("x", "y", "width", "height"):
            numeric(sprite.get(field), f"Sprite {sprite_id}.{field}")
        file = file_by_id[sprite["imageFileId"]]
        expected_url = meta["imageBaseUrl"] + __import__("urllib.parse", fromlist=["quote"]).quote(file["awsFilename"].lstrip("/"), safe="/")
        require(sprite.get("imageUrl") == expected_url, f"Sprite {sprite_id} image URL does not match its file record")

    character_ids = set()
    numeric_fields = ("hp", "pilot", "attack", "repair", "weapon", "science", "engine", "research",
                      "finalHp", "finalPilot", "finalAttack", "finalRepair", "finalWeapon", "finalScience",
                      "finalEngine", "finalResearch", "maxLevel", "profileSpriteId")
    for character in characters:
        cid = character.get("id")
        require(isinstance(cid, str) and cid.isdigit() and int(cid) > 0, f"Invalid character ID: {cid!r}")
        require(cid not in character_ids, f"Duplicate character ID: {cid}")
        character_ids.add(cid)
        for field in ("nameEn", "nameRu", "descriptionEn", "descriptionRu", "rarity", "ability", "gender", "race"):
            require(isinstance(character.get(field), str) and character[field].strip(),
                    f"Character {cid} missing {field}")
        for field in numeric_fields:
            numeric(character.get(field), f"Character {cid}.{field}")
        collection_id = character.get("collectionId")
        require(isinstance(collection_id, str) and collection_id.isdigit(),
                f"Character {cid} has invalid collectionId")
        require(collection_id == "0" or collection_id in collection_ids,
                f"Character {cid} references missing collection {collection_id}")
        parts = character.get("parts")
        require(isinstance(parts, list) and parts, f"Character {cid} has no sprite parts")
        for part in parts:
            for field in ("id", "name", "type", "standardSpriteId"):
                require(isinstance(part.get(field), str) and part[field].strip(),
                        f"Character {cid} sprite part missing {field}")
            for field in ("standardSpriteId", "actionSpriteId"):
                sprite_id = part.get(field)
                require(sprite_id in (None, "", "0") or sprite_id in sprite_by_id,
                        f"Character {cid} references missing {field} {sprite_id}")
        profile_id = character.get("profileSpriteId")
        require(profile_id in (None, "", "0") or profile_id in sprite_by_id,
                f"Character {cid} references missing profile sprite {profile_id}")
    return len(characters), len(collections)


def main() -> int:
    try:
        characters, collections = validate()
    except (OSError, json.JSONDecodeError, ValueError) as error:
        print(f"Official crew catalog validation failed: {error}", file=sys.stderr)
        return 1
    print(f"Official crew catalog valid: {characters} character designs, {collections} collections; "
          "bilingual stats, collection links, sprite coordinates and official image files verified.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
