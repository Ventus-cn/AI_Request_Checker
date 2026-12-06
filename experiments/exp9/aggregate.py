#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把三版结果、对比、稳定性、提交信息汇总为报告数据。"""
from __future__ import annotations

import json
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RESULTS = ROOT / "results"


def load(name, default=None):
    path = RESULTS / name
    if not path.exists():
        return default
    return json.loads(path.read_text(encoding="utf-8"))


def git_head():
    try:
        return subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], cwd=str(ROOT.parent.parent),
                                       text=True).strip()
    except Exception:
        return ""


def main():
    testset = json.loads((ROOT / "testset.json").read_text(encoding="utf-8"))
    labels = {label: load(f"{label}/results.json", {}) for label in ("baseline", "round1", "round2")}
    comparison = load("comparison.json", {})
    stability = load("stability.json", {})
    categories = {}
    for case in testset["cases"]:
        categories[case["category"]] = categories.get(case["category"], 0) + 1
    cases = []
    for case in testset["cases"]:
        row = {"id": case["id"], "category": case["category"], "title": case["title"], "input": case["input"],
               "allowedKinds": case.get("allowedKinds", []), "judgeRules": case.get("judgeRules", [])}
        for label in ("baseline", "round1", "round2"):
            r = next((x for x in labels[label].get("cases", []) if x["caseId"] == case["id"]), {})
            row[label] = {k: r.get(k) for k in ("state", "status", "requirementKind", "elapsedMs", "durationMs",
                                                 "attempts", "promptTokens", "completionTokens", "humanUsable",
                                                 "humanNote", "failures", "checks", "taskId", "errorCode")}
        cases.append(row)
    payload = {
        "generatedAt": __import__("datetime").datetime.now().isoformat(timespec="seconds"),
        "gitHead": git_head(),
        "testset": {"total": testset["total"], "categories": categories,
                    "sha256": __import__("hashlib").sha256((ROOT / "testset.json").read_bytes()).hexdigest()},
        "summaries": {label: labels[label].get("summary", {}) for label in labels},
        "comparison": comparison,
        "stability": stability,
        "cases": cases,
    }
    (RESULTS / "report_data.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    print("report_data.json", len(cases), "cases")


if __name__ == "__main__":
    main()
