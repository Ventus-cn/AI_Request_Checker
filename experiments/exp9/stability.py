#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""汇总基线与最终版的重复运行结果。"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RESULTS = ROOT / "results"


def load(label):
    path = RESULTS / label / "results.json"
    if not path.exists():
        return []
    return json.loads(path.read_text(encoding="utf-8"))["cases"]


def main():
    base = load("stability-baseline")
    final = load("stability-final")
    cases = {}
    for row in base:
        cases.setdefault(row["caseId"], {"id": row["caseId"], "title": row["title"], "baseline": [], "final": []})["baseline"].append(row)
    for row in final:
        cases.setdefault(row["caseId"], {"id": row["caseId"], "title": row["title"], "baseline": [], "final": []})["final"].append(row)
    rows = []
    for cid, item in cases.items():
        row = {"id": cid, "title": item["title"]}
        for key in ("baseline", "final"):
            runs = item[key]
            row[key] = {
                "runs": len(runs),
                "passed": sum(1 for r in runs if r.get("autoPass")),
                "statuses": [r.get("status") or r.get("httpStatus") for r in runs],
                "kinds": [r.get("requirementKind") for r in runs],
                "elapsedMs": [r.get("elapsedMs") for r in runs],
                "stable": len({r.get("autoPass") for r in runs}) <= 1,
            }
        rows.append(row)
    payload = {"rows": rows,
               "baseline": {"cases": len(rows), "runs": len(base), "passedRuns": sum(1 for r in base if r.get("autoPass"))},
               "final": {"cases": len(rows), "runs": len(final), "passedRuns": sum(1 for r in final if r.get("autoPass"))}}
    (RESULTS / "stability.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(payload["baseline"], ensure_ascii=False), json.dumps(payload["final"], ensure_ascii=False))


if __name__ == "__main__":
    main()
