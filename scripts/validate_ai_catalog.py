#!/usr/bin/env python3
"""Validate the provenance and structural integrity of the bundled PSS1 AI catalogue."""
from __future__ import annotations

import json
import re
import sys
from collections import Counter, defaultdict
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CATALOG_PATH = ROOT / "app/src/main/assets/ai-command-reference.json"
EXPECTED_COUNTS = {"condition": 610, "action": 96}


class CatalogValidationError(Exception):
    pass


def require(condition: bool, message: str) -> None:
    if not condition:
        raise CatalogValidationError(message)


def display_labels(rows: list[dict]) -> list[str]:
    """Mirror MainActivity's user-facing duplicate-label disambiguation."""
    base_labels = []
    for row in rows:
        english = row["name_en"].strip()
        russian = row["name_ru"].strip()
        base_labels.append(english if not russian or russian == english else f"{english} — {russian}")

    base_counts = Counter(base_labels)
    description_counts = Counter(
        (base, row.get("description_ru", "").strip())
        for base, row in zip(base_labels, rows)
    )
    occurrences: defaultdict[str, int] = defaultdict(int)
    labels = []
    for base, row in zip(base_labels, rows):
        label = base
        if base_counts[base] > 1:
            description = row.get("description_ru", "").strip()
            if description and description_counts[(base, description)] == 1:
                label = f"{base} — {description}"
            else:
                occurrences[base] += 1
                label = f"{base} (вариант {occurrences[base]})"
        labels.append(label)
    return labels


def validate() -> tuple[int, int]:
    require(CATALOG_PATH.is_file(), f"Catalogue file not found: {CATALOG_PATH}")
    try:
        root = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        raise CatalogValidationError(f"Cannot read catalogue JSON: {error}") from error

    require(root.get("schema_version") == "1.1", "Unexpected catalogue schema_version")
    require(root.get("game") == "PSS1", "Catalogue game marker must be PSS1")
    for field in ("source_file", "english_catalog_source", "matching_method", "warning"):
        require(isinstance(root.get(field), str) and root[field].strip(),
                f"Missing catalogue provenance/warning field: {field}")
    require("row order" in root["matching_method"].lower(),
            "Catalogue matching method must disclose its row-order mapping")
    require("proves runtime compatibility" in root["warning"].lower(),
            "Catalogue warning must state that catalogue presence does not prove runtime compatibility")

    commands = root.get("commands")
    require(isinstance(commands, list), "commands must be a JSON array")
    declared = root.get("counts")
    require(isinstance(declared, dict), "counts metadata is missing")

    totals = {}
    for kind, prefix in (("condition", "C"), ("action", "A")):
        rows = [row for row in commands if isinstance(row, dict) and row.get("kind") == kind]
        expected = EXPECTED_COUNTS[kind]
        require(len(rows) == expected, f"Expected {expected} {kind} rows, found {len(rows)}")
        require(declared.get("conditions" if kind == "condition" else "actions") == expected,
                f"Declared {kind} count does not match expected snapshot")

        ids = []
        for index, row in enumerate(rows, start=1):
            code = row.get("id")
            require(isinstance(code, str) and re.fullmatch(prefix + r"\d{3,}", code) is not None,
                    f"Invalid {kind} catalogue code at row {index}: {code!r}")
            ids.append(code)
            for field in ("name_en", "name_ru", "required_research_ru", "source"):
                require(isinstance(row.get(field), str) and row[field].strip(),
                        f"{kind} {code} has a missing or empty {field}")
            require(isinstance(row.get("semantics_verified"), bool),
                    f"{kind} {code} semantics_verified must be boolean")
            if row["semantics_verified"]:
                require(isinstance(row.get("semantics_source"), str) and row["semantics_source"].strip(),
                        f"{kind} {code} is marked verified without semantics_source evidence")
            if kind == "condition":
                require(isinstance(row.get("description_ru"), str) and row["description_ru"].strip(),
                        f"Condition {code} is missing its source description")
            else:
                require(row.get("description_ru", "") == "",
                        f"Action {code} must not invent a source DOCX description")
                require(row.get("description_source_class") == "THIRD_PARTY_CATALOGUE",
                        f"Action {code} third-party description provenance is not labelled")
                require(row.get("description_source_url") == "https://pixel-prestige.com/AI-list.php",
                        f"Action {code} has an unexpected third-party description source")
                try:
                    date.fromisoformat(row.get("description_reviewed_on", ""))
                except ValueError as error:
                    raise CatalogValidationError(
                        f"Action {code} has an invalid description_reviewed_on date"
                    ) from error
                require(isinstance(row.get("description_en_third_party"), str)
                        and row["description_en_third_party"].strip(),
                        f"Action {code} is missing its separately sourced third-party description")

        require(len(set(ids)) == expected, f"Duplicate {kind} catalogue IDs detected")
        expected_ids = [f"{prefix}{number:03d}" for number in range(1, expected + 1)]
        require(ids == expected_ids,
                f"{kind} codes must be contiguous and retain source row order")
        labels = display_labels(rows)
        require(len(set(labels)) == len(rows),
                f"User-facing {kind} labels collide; a catalogue entry would be hidden")
        totals[kind] = len(rows)

    require(len(commands) == sum(EXPECTED_COUNTS.values()),
            "Unexpected command kinds or malformed rows exist in commands")
    return totals["condition"], totals["action"]


def main() -> int:
    try:
        conditions, actions = validate()
    except CatalogValidationError as error:
        print(f"AI catalogue validation failed: {error}", file=sys.stderr)
        return 1
    print(f"AI catalogue valid: {conditions} conditions, {actions} actions; "
          f"{conditions + actions} unique local catalogue codes.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
