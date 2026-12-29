#!/usr/bin/env python3
"""Validate coordination task records and detect overlapping active file locks."""

from __future__ import annotations

import argparse
import fnmatch
import json
import re
import sys
from datetime import datetime
from pathlib import Path
from typing import Any

TASK_ID = re.compile(r"^TASK-[0-9]{8}-[a-z0-9][a-z0-9-]*$")
VALID_STATUSES = {"queued", "active", "blocked", "completed", "cancelled"}


def normalized_path(value: str) -> str:
    value = value.strip().replace("\\", "/")
    while value.startswith("./"):
        value = value[2:]
    return value.rstrip("/")


def paths_overlap(left: str, right: str) -> bool:
    """Return true for exact, parent/child, or glob-pattern overlap."""
    a, b = normalized_path(left), normalized_path(right)
    if not a or not b:
        return False
    if a == b or a.startswith(b + "/") or b.startswith(a + "/"):
        return True
    if fnmatch.fnmatchcase(a, b) or fnmatch.fnmatchcase(b, a):
        return True
    for candidate in (a + "/__coordination_probe__", b + "/__coordination_probe__"):
        if fnmatch.fnmatchcase(candidate, a) or fnmatch.fnmatchcase(candidate, b):
            return True
    return False


def validate_task(path: Path, data: Any, errors: list[str]) -> None:
    prefix = str(path)
    if not isinstance(data, dict):
        errors.append(f"{prefix}: task document must be a JSON object")
        return
    required = {"id", "title", "owner", "status", "created_at", "files", "summary", "verification"}
    missing = sorted(required - data.keys())
    if missing:
        errors.append(f"{prefix}: missing required fields: {', '.join(missing)}")
    unknown = sorted(data.keys() - required - {"notes"})
    if unknown:
        errors.append(f"{prefix}: unknown fields: {', '.join(unknown)}")
    task_id = data.get("id")
    if not isinstance(task_id, str) or not TASK_ID.fullmatch(task_id):
        errors.append(f"{prefix}: id must match TASK-YYYYMMDD-short-name")
    for field in ("title", "owner", "summary"):
        if not isinstance(data.get(field), str) or not data[field].strip():
            errors.append(f"{prefix}: '{field}' must be a non-empty string")
    if data.get("status") not in VALID_STATUSES:
        errors.append(f"{prefix}: status must be one of {', '.join(sorted(VALID_STATUSES))}")
    created = data.get("created_at")
    if isinstance(created, str):
        try:
            datetime.fromisoformat(created.replace("Z", "+00:00"))
        except ValueError:
            errors.append(f"{prefix}: created_at must be an ISO-8601 date-time")
    files = data.get("files")
    if not isinstance(files, list) or not files:
        errors.append(f"{prefix}: files must be a non-empty array")
    else:
        seen: set[str] = set()
        for item in files:
            if not isinstance(item, str) or not item.strip():
                errors.append(f"{prefix}: every files entry must be a non-empty string")
                continue
            normalized = normalized_path(item)
            if normalized.startswith("/") or re.match(r"^[A-Za-z]:", normalized) or ".." in normalized.split("/"):
                errors.append(f"{prefix}: file lock must be repository-relative and cannot contain '..': {item}")
            if normalized in seen:
                errors.append(f"{prefix}: duplicate file lock: {item}")
            seen.add(normalized)
    for field in ("verification", "notes"):
        if field in data and (not isinstance(data[field], list) or not all(isinstance(x, str) for x in data[field])):
            errors.append(f"{prefix}: '{field}' must be an array of strings")


def load_tasks(directory: Path, errors: list[str]) -> list[tuple[Path, dict[str, Any]]]:
    tasks: list[tuple[Path, dict[str, Any]]] = []
    if not directory.exists():
        errors.append(f"Missing coordination directory: {directory}")
        return tasks
    for path in sorted(directory.glob("*.json")):
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as exc:
            errors.append(f"{path}: cannot read valid JSON ({exc})")
            continue
        validate_task(path, data, errors)
        if isinstance(data, dict):
            tasks.append((path, data))
    return tasks


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1], help="repository root")
    args = parser.parse_args()
    root = args.root.resolve()
    errors: list[str] = []
    active = load_tasks(root / "coordination" / "active", errors)
    queued = load_tasks(root / "coordination" / "tasks", errors)
    ids: dict[str, Path] = {}
    for path, task in active + queued:
        task_id = task.get("id")
        if isinstance(task_id, str):
            if task_id in ids:
                errors.append(f"Duplicate task id '{task_id}' in {ids[task_id]} and {path}")
            else:
                ids[task_id] = path
    locks: list[tuple[str, str, Path]] = []
    for path, task in active:
        if task.get("status") not in {"active", "blocked"}:
            errors.append(f"{path}: only active/blocked tasks may remain in coordination/active; archive closed tasks")
            continue
        for locked in task.get("files", []) if isinstance(task.get("files"), list) else []:
            if isinstance(locked, str):
                locks.append((normalized_path(locked), str(task.get("id", path.stem)), path))
    for index, (left, left_id, left_file) in enumerate(locks):
        for right, right_id, right_file in locks[index + 1:]:
            if left_id != right_id and paths_overlap(left, right):
                errors.append(f"LOCK CONFLICT: {left_id} ({left_file}) locks '{left}' and {right_id} ({right_file}) locks '{right}'")
    if errors:
        print("Coordination guard: FAILED")
        for error in errors:
            print(f"- {error}")
        return 1
    print(f"Coordination guard: OK ({len(active)} active, {len(queued)} queued task(s), no lock conflicts)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
