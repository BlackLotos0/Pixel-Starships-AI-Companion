#!/usr/bin/env python3
"""Validate public battle records and generate evidence-only aggregate analysis."""
import json
import math
import pathlib
import sys
from collections import defaultdict

ROOT = pathlib.Path(__file__).resolve().parents[1]
DATA = ROOT / "training-data" / "battles"
OUT = ROOT / "training-data" / "analysis" / "latest.json"


def main():
    records, invalid = [], []
    if DATA.exists():
        for path in sorted(DATA.rglob("*.json")):
            try:
                item = json.loads(path.read_text(encoding="utf-8"))
                if not isinstance(item, dict):
                    raise ValueError("root must be an object")
                if item.get("schema_version") != 1:
                    raise ValueError("unsupported schema_version")
                if not isinstance(item.get("record_id"), str) or len(item["record_id"]) != 64:
                    raise ValueError("record_id must be a SHA-256 hex string")
                if not isinstance(item.get("rules"), str) or not isinstance(item.get("crew"), str):
                    raise ValueError("rules and crew must be strings")
                if not isinstance(item.get("won"), bool):
                    raise ValueError("won must be boolean")
                rating = item.get("rating")
                if not isinstance(rating, int) or isinstance(rating, bool) or not 1 <= rating <= 5:
                    raise ValueError("rating must be an integer from 1 to 5")
                context = item.get("model_context")
                probability = None
                if context is not None:
                    if not isinstance(context, dict):
                        raise ValueError("model_context must be an object")
                    raw = context.get("model_win_probability")
                    if raw is not None:
                        if isinstance(raw, bool) or not isinstance(raw, (int, float)) or not math.isfinite(raw) or not 0 <= raw <= 1:
                            raise ValueError("model_win_probability must be between 0 and 1")
                        probability = float(raw)
                records.append((item, probability))
            except Exception as exc:
                invalid.append({"file": str(path.relative_to(ROOT)), "error": str(exc)})

    groups = defaultdict(list)
    for item, probability in records:
        groups[(item["rules"], item["crew"])].append((item, probability))

    combinations = []
    for (rules, crew), values in sorted(groups.items()):
        wins = sum(1 for item, _ in values if item["won"])
        combinations.append({
            "rules": rules,
            "crew": crew,
            "battles": len(values),
            "wins": wins,
            "losses": len(values) - wins,
            "observed_win_rate": round(wins / len(values), 4),
            "average_user_rating": round(sum(item["rating"] for item, _ in values) / len(values), 3),
            "predicted_battles": sum(1 for _, p in values if p is not None),
        })

    # Compare crew only inside exactly matching battle contexts. This avoids
    # mixing easy and difficult matchups into one apparent crew ranking.
    context_groups = defaultdict(list)
    context_missing = 0
    context_fields = ("your_attack", "your_defense", "enemy_attack", "enemy_defense")
    for item, probability in records:
        context = item.get("model_context")
        if not isinstance(context, dict) or any(
            isinstance(context.get(field), bool) or not isinstance(context.get(field), int)
            or not 0 <= context[field] <= 100 for field in context_fields
        ):
            context_missing += 1
            continue
        context_key = (item["rules"],) + tuple(context[field] for field in context_fields)
        context_groups[context_key].append(item)

    matched_context_comparisons = []
    candidate_tests = []
    for key, values in sorted(context_groups.items(), key=lambda pair: pair[0]):
        by_crew = defaultdict(list)
        for item in values:
            by_crew[item["crew"]].append(item)
        if len(by_crew) < 2:
            continue
        crew_results = []
        for crew, battles in sorted(by_crew.items()):
            wins = sum(1 for battle in battles if battle["won"])
            crew_results.append({
                "crew": crew, "battles": len(battles), "wins": wins,
                "losses": len(battles) - wins,
                "observed_win_rate": round(wins / len(battles), 4),
            })
        eligible = all(result["battles"] >= 5 for result in crew_results)
        matched_context_comparisons.append({
            "rules": key[0], "your_attack": key[1], "your_defense": key[2],
            "enemy_attack": key[3], "enemy_defense": key[4],
            "crew_results": crew_results,
            "eligible_for_descriptive_comparison": eligible,
            "minimum_battles_per_crew": min(result["battles"] for result in crew_results),
        })
        candidate_tests.append({
            "rules": key[0],
            "context": {"your_attack": key[1], "your_defense": key[2], "enemy_attack": key[3], "enemy_defense": key[4]},
            "crew_candidates": [result["crew"] for result in crew_results],
            "existing_battles_per_crew": {result["crew"]: result["battles"] for result in crew_results},
            "status": "enough_data_for_descriptive_comparison" if eligible else "needs_more_observations",
            "recommendation": "Run controlled simulator comparisons with the same context; observed outcomes alone do not prove a crew caused the difference.",
        })

    predicted = [(item, p) for item, p in records if p is not None]
    brier = None
    calibration = []
    if predicted:
        brier = round(sum((p - (1.0 if item["won"] else 0.0)) ** 2 for item, p in predicted) / len(predicted), 6)
        for lower in (0.0, 0.2, 0.4, 0.6, 0.8):
            upper = lower + 0.2
            bucket = [(item, p) for item, p in predicted if lower <= p < upper or (upper == 1.0 and p == 1.0)]
            if bucket:
                calibration.append({
                    "predicted_range": [lower, upper],
                    "samples": len(bucket),
                    "mean_predicted_win_probability": round(sum(p for _, p in bucket) / len(bucket), 4),
                    "observed_win_rate": round(sum(1 for item, _ in bucket if item["won"]) / len(bucket), 4),
                })

    surprises = []
    for item, p in predicted:
        actual = 1.0 if item["won"] else 0.0
        gap = abs(p - actual)
        if gap >= 0.30:
            surprises.append({
                "record_id": item["record_id"],
                "rules": item["rules"],
                "crew": item["crew"],
                "outcome": "win" if item["won"] else "loss",
                "predicted_win_probability": round(p, 4),
                "absolute_prediction_error": round(gap, 4),
            })
    surprises.sort(key=lambda x: (-x["absolute_prediction_error"], x["record_id"]))

    report = {
        "analysis_schema_version": 1,
        "records_valid": len(records),
        "records_invalid": len(invalid),
        "records_with_prediction": len(predicted),
        "overall_wins": sum(1 for item, _ in records if item["won"]),
        "overall_losses": sum(1 for item, _ in records if not item["won"]),
        "overall_observed_win_rate": round(sum(1 for item, _ in records if item["won"]) / len(records), 4) if records else None,
        "brier_score": brier,
        "calibration_buckets": calibration,
        "crew_rule_combinations": combinations,
        "context_matched_crew_comparisons": matched_context_comparisons,
        "candidate_simulator_tests": candidate_tests,
        "records_without_complete_numeric_battle_context": context_missing,
        "surprising_outcomes": surprises[:100],
        "invalid_records": invalid[:100],
        "limitations": [
            "Aggregates describe only uploaded records; they do not establish causation.",
            "Crew combinations with small sample counts are descriptive, not reliable rankings.",
            "Missing model probabilities are not inferred or reconstructed.",
            "No room, ship, equipment or battle mechanics are inferred from absent fields.",
            "Context-matched crew comparisons require identical rules and identical recorded attack/defense inputs.",
            "A candidate simulator test is a hypothesis only; it is not an automatic training update or a causal claim."
        ]
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Valid records: {len(records)}; invalid: {len(invalid)}; combinations: {len(combinations)}; predictions: {len(predicted)}")
    if invalid:
        print("Invalid record(s) found; report includes details.")
        return 1
    return 0

if __name__ == "__main__":
    sys.exit(main())
