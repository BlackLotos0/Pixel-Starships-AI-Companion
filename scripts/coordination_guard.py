#!/usr/bin/env python3
"""Validate repository task claims and report planned work overlaps.

This is an advisory consistency checker, not a distributed lock. GitHub remains
the source of truth; simultaneous claim creation can still race.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
ACTIVE = ROOT / "coordination" / "active"
STATUSES = {"active", "blocked", "completed", "stopped"}
LIVE_STATUSES = {"active", "blocked"}
ID_RE = re.compile(r"^[a-z0-9][a-z0-9-]{2,63}$")
ACTION_RE = re.compile(r"^[a-z0-9][a-z0-9-]{1,63}$")
ALLOWED_FIELDS = {
    "id", "title", "goal", "paths", "exclusive_actions", "status", "blocked_by"
}
REQUIRED_FIELDS = {"id", "title", "goal", "paths", "exclusive_actions", "status"}


def normalize_path(value: str) -> str:
    """Return a safe, case-folded repository-relative path."""
    value = value.replace("\\", "/")
    if not value or value.startswith("/") or re.match(r"^[a-zA-Z]:", value):
        raise ValueError("must be a non-empty repository-relative path")
    parts = value.split("/")
    if any(part in ("", ".", "..") for part in parts):
        raise ValueError("empty, '.' and '..' path segments are not allowed")
    if any(char in value for char in "*?[]"):
        raise ValueError("wildcards are not allowed")
    if any(ord(char) < 32 for char in value):
        raise ValueError("control characters are not allowed")
    return "/".join(parts).casefold()


def paths_overlap(left: str, right: str) -> bool:
    """Treat equal paths and parent/child paths as overlapping."""
    return (
        left == right
        or left.startswith(right + "/")
        or right.startswith(left + "/")
    )


def _error(errors: list[str], filename: Path, message: str) -> None:
    errors.append(f"{filename.as_posix()}: {message}")


def validate_board(active_dir: Path = ACTIVE) -> dict[str, Any]:
    """Validate all JSON claims in active_dir without modifying the filesystem."""
    errors: list[str] = []
    warnings: list[str] = []
    claims: list[tuple[dict[str, Any], list[str], Path]] = []

    if not active_dir.exists():
        return {
            "ok": True,
            "active_claims": 0,
            "errors": errors,
            "warnings": warnings,
        }
    if not active_dir.is_dir():
        return {
            "ok": False,
            "active_claims": 0,
            "errors": [f"{active_dir}: active claims path is not a directory"],
            "warnings": warnings,
        }

    for file in sorted(active_dir.glob("*.json")):
        try:
            data = json.loads(file.read_text(encoding="utf-8"))
        except (OSError, UnicodeError, json.JSONDecodeError) as exc:
            _error(errors, file, f"invalid JSON or unreadable file: {exc}")
            continue

        if not isinstance(data, dict):
            _error(errors, file, "claim must be a JSON object")
            continue

        missing = sorted(REQUIRED_FIELDS - data.keys())
        unknown = sorted(data.keys() - ALLOWED_FIELDS)
        if missing:
            _error(errors, file, "missing required fields: " + ", ".join(missing))
        if unknown:
            _error(errors, file, "unknown fields: " + ", ".join(unknown))
        if missing or unknown:
            continue

        claim_id = data["id"]
        if not isinstance(claim_id, str) or not ID_RE.fullmatch(claim_id):
            _error(errors, file, "id must match ^[a-z0-9][a-z0-9-]{2,63}$")
            continue
        if file.stem != claim_id:
            _error(errors, file, f"filename must be {claim_id}.json")

        valid_text = True
        for field in ("title", "goal"):
            value = data[field]
            if not isinstance(value, str) or not value.strip():
                _error(errors, file, f"{field} must be a non-empty string")
                valid_text = False

        status = data["status"]
        if not isinstance(status, str) or status not in STATUSES:
            _error(errors, file, f"status must be one of: {', '.join(sorted(STATUSES))}")
            continue
        if "blocked_by" in data and (
            not isinstance(data["blocked_by"], str) or not data["blocked_by"].strip()
        ):
            _error(errors, file, "blocked_by must be a non-empty string when present")
            valid_text = False

        raw_paths = data["paths"]
        if not isinstance(raw_paths, list) or not all(
            isinstance(item, str) for item in raw_paths
        ):
            _error(errors, file, "paths must be an array of strings")
            continue
        normalized_paths: list[str] = []
        for item in raw_paths:
            try:
                normalized_paths.append(normalize_path(item))
            except ValueError as exc:
                _error(errors, file, f"invalid path {item!r}: {exc}")
        if len(normalized_paths) != len(set(normalized_paths)):
            _error(errors, file, "paths contains duplicate entries after normalization")

        raw_actions = data["exclusive_actions"]
        if not isinstance(raw_actions, list) or not all(
            isinstance(item, str) for item in raw_actions
        ):
            _error(errors, file, "exclusive_actions must be an array of strings")
            continue
        if len(raw_actions) != len(set(raw_actions)):
            _error(errors, file, "exclusive_actions contains duplicate entries")
        for action in raw_actions:
            if not ACTION_RE.fullmatch(action):
                _error(errors, file, f"invalid exclusive action {action!r}")

        if valid_text and status in LIVE_STATUSES:
            claims.append((data, normalized_paths, file))

    seen_ids: dict[str, Path] = {}
    for data, _, file in claims:
        claim_id = data["id"]
        if claim_id in seen_ids:
            _error(
                errors,
                file,
                f"duplicate active task id {claim_id!r}; also declared in {seen_ids[claim_id]}",
            )
        else:
            seen_ids[claim_id] = file

    for index, (left, left_paths, left_file) in enumerate(claims):
        for right, right_paths, right_file in claims[index + 1 :]:
            for left_path in left_paths:
                for right_path in right_paths:
                    if paths_overlap(left_path, right_path):
                        warnings.append(
                            "path overlap: "
                            f"{left['id']} ({left_path}) <-> "
                            f"{right['id']} ({right_path}); coordinate the exact hunks"
                        )
            shared_actions = sorted(
                set(left["exclusive_actions"]) & set(right["exclusive_actions"])
            )
            for action in shared_actions:
                _error(
                    errors,
                    right_file,
                    f"exclusive action conflict {action!r} with task {left['id']!r} "
                    f"({left_file.name})",
                )

    return {
        "ok": not errors,
        "active_claims": len(claims),
        "errors": errors,
        "warnings": warnings,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["check"])
    parser.add_argument("--json", action="store_true", dest="as_json")
    args = parser.parse_args(argv)

    result = validate_board()
    if args.as_json:
        print(json.dumps(result, ensure_ascii=False, indent=2))
    else:
        print(f"Active claims checked: {result['active_claims']}")
        for warning in result["warnings"]:
            print("WARNING: " + warning)
        for error in result["errors"]:
            print("ERROR: " + error)
        print("PASS" if result["ok"] else "FAIL")
    return 0 if result["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
