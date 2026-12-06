#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""三版逐用例对比：新增通过、仍未通过、由通过变未通过。"""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RESULTS = ROOT / "results"
LABELS = ["baseline", "round1", "round2"]


def load(label):
    path = RESULTS / label / "results.json"
    if not path.exists():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    return {r["caseId"]: r for r in data["cases"]}


def main():
    tables = {label: load(label) for label in LABELS}
    ids = sorted(set().union(*[set(t) for t in tables.values()]))
    rows = []
    for cid in ids:
        states = {label: (tables[label].get(cid) or {}).get("state", "—") for label in LABELS}
        if states["baseline"] == "FAIL" and states["round1"] == "PASS":
            change = "第一轮新增通过"
        elif states["baseline"] == "FAIL" and states["round2"] == "PASS":
            change = "第二轮新增通过"
        elif states["baseline"] == "PASS" and states["round2"] == "FAIL":
            change = "由通过变未通过"
        elif states["round2"] == "FAIL":
            change = "仍未通过"
        elif states["round2"] == "PASS":
            change = "保持通过"
        else:
            change = "未执行/未知"
        rows.append({
            "id": cid,
            "title": (tables["baseline"].get(cid) or next((tables[l][cid] for l in LABELS if cid in tables[l]), {})).get("title", ""),
            "category": (tables["baseline"].get(cid) or next((tables[l][cid] for l in LABELS if cid in tables[l]), {})).get("category", ""),
            "baseline": states["baseline"], "round1": states["round1"], "round2": states["round2"],
            "change": change,
            "baselineMs": (tables["baseline"].get(cid) or {}).get("elapsedMs"),
            "round1Ms": (tables["round1"].get(cid) or {}).get("elapsedMs"),
            "round2Ms": (tables["round2"].get(cid) or {}).get("elapsedMs"),
            "baselineFailures": (tables["baseline"].get(cid) or {}).get("failures", []),
            "round2Failures": (tables["round2"].get(cid) or {}).get("failures", []),
            "baselineNote": (tables["baseline"].get(cid) or {}).get("humanNote", ""),
            "round2Note": (tables["round2"].get(cid) or {}).get("humanNote", ""),
        })
    summary = {
        "total": len(rows),
        "newlyPassedRound1": sum(1 for r in rows if r["change"] == "第一轮新增通过"),
        "newlyPassedRound2": sum(1 for r in rows if r["change"] == "第二轮新增通过"),
        "stillFailed": sum(1 for r in rows if r["change"] == "仍未通过"),
        "regressed": sum(1 for r in rows if r["change"] == "由通过变未通过"),
        "keptPassed": sum(1 for r in rows if r["change"] == "保持通过"),
    }
    payload = {"summary": summary, "rows": rows}
    (RESULTS / "comparison.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    lines = ["# 三版逐用例对比", "",
             f"- 总数：{summary['total']}；第一轮新增通过：{summary['newlyPassedRound1']}；第二轮新增通过：{summary['newlyPassedRound2']}；仍未通过：{summary['stillFailed']}；回退：{summary['regressed']}；保持通过：{summary['keptPassed']}",
             "", "| 编号 | 基线 | 第一轮 | 第二轮 | 变化 | 基线耗时 | 第二轮耗时 |",
             "|---|---|---|---|---|---|---|"]
    for r in rows:
        lines.append(f"| {r['id']} | {r['baseline']} | {r['round1']} | {r['round2']} | {r['change']} | {r['baselineMs']} | {r['round2Ms']} |")
    (RESULTS / "comparison.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False))


if __name__ == "__main__":
    main()
