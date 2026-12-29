import json
import tempfile
import unittest
from pathlib import Path

import coordination_guard as guard


class CoordinationGuardTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.board = Path(self.temp.name)

    def tearDown(self):
        self.temp.cleanup()

    def write_claim(self, claim_id, **overrides):
        claim = {
            "id": claim_id,
            "title": "Test task",
            "goal": "Verify coordination guard behavior",
            "paths": ["src/example.py"],
            "exclusive_actions": [],
            "status": "active",
        }
        claim.update(overrides)
        (self.board / f"{claim_id}.json").write_text(
            json.dumps(claim), encoding="utf-8"
        )

    def test_empty_board_passes_without_creating_directory(self):
        missing = self.board / "missing"
        result = guard.validate_board(missing)
        self.assertTrue(result["ok"])
        self.assertEqual(result["active_claims"], 0)
        self.assertFalse(missing.exists())

    def test_valid_claim_passes(self):
        self.write_claim("task-alpha")
        result = guard.validate_board(self.board)
        self.assertTrue(result["ok"], result["errors"])
        self.assertEqual(result["active_claims"], 1)

    def test_parent_child_path_overlap_is_warning_not_error(self):
        self.write_claim("task-alpha", paths=["src"])
        self.write_claim("task-bravo", paths=["src/example.py"])
        result = guard.validate_board(self.board)
        self.assertTrue(result["ok"], result["errors"])
        self.assertEqual(len(result["warnings"]), 1)
        self.assertIn("path overlap", result["warnings"][0])

    def test_exact_exclusive_action_conflict_fails(self):
        self.write_claim("task-alpha", exclusive_actions=["release-publication"])
        self.write_claim("task-bravo", exclusive_actions=["release-publication"])
        result = guard.validate_board(self.board)
        self.assertFalse(result["ok"])
        self.assertTrue(any("exclusive action conflict" in item for item in result["errors"]))

    def test_completed_claim_does_not_conflict(self):
        self.write_claim(
            "task-alpha",
            exclusive_actions=["release-publication"],
            status="completed",
        )
        self.write_claim("task-bravo", exclusive_actions=["release-publication"])
        result = guard.validate_board(self.board)
        self.assertTrue(result["ok"], result["errors"])
        self.assertEqual(result["active_claims"], 1)

    def test_invalid_status_type_is_reported_not_crashed(self):
        self.write_claim("task-alpha", status=[])
        result = guard.validate_board(self.board)
        self.assertFalse(result["ok"])
        self.assertTrue(any("status must be one of" in item for item in result["errors"]))

    def test_absolute_and_traversal_paths_are_rejected(self):
        for invalid in ("/etc/passwd", "../secret.txt", "src/../../secret", "C:\\temp\\x"):
            with self.subTest(path=invalid):
                with tempfile.TemporaryDirectory() as temp:
                    board = Path(temp)
                    self.write_claim("task-alpha", paths=[invalid])
                    result = guard.validate_board(board)
                    self.assertFalse(result["ok"])
                    self.assertTrue(any("invalid path" in item for item in result["errors"]))

    def test_duplicate_paths_after_normalization_are_rejected(self):
        self.write_claim("task-alpha", paths=["src/Example.py", "SRC/example.py"])
        result = guard.validate_board(self.board)
        self.assertFalse(result["ok"])
        self.assertTrue(any("duplicate entries after normalization" in item for item in result["errors"]))

    def test_duplicate_active_task_ids_are_rejected(self):
        self.write_claim("task-alpha")
        (self.board / "task-alpha-copy.json").write_text(
            json.dumps({
                "id": "task-alpha",
                "title": "Second task",
                "goal": "Duplicate id test",
                "paths": ["docs/readme.md"],
                "exclusive_actions": [],
                "status": "active",
            }),
            encoding="utf-8",
        )
        result = guard.validate_board(self.board)
        self.assertFalse(result["ok"])
        self.assertTrue(any("duplicate active task id" in item for item in result["errors"]))

    def test_unknown_fields_are_rejected(self):
        self.write_claim("task-alpha", secret="must-not-be-here")
        result = guard.validate_board(self.board)
        self.assertFalse(result["ok"])
        self.assertTrue(any("unknown fields" in item for item in result["errors"]))

    def test_malformed_json_is_reported(self):
        (self.board / "broken.json").write_text("{not-json", encoding="utf-8")
        result = guard.validate_board(self.board)
        self.assertFalse(result["ok"])
        self.assertTrue(any("invalid JSON" in item for item in result["errors"]))

    def test_backslash_paths_are_normalized(self):
        self.assertEqual(guard.normalize_path(r"src\core\File.java"), "src/core/file.java")


if __name__ == "__main__":
    unittest.main()
