#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""在不重复调用模型的情况下，按 judgments.json 重新计算已有结果。"""
from __future__ import annotations

import argparse
import json
import statistics
from pathlib import Path

import checks

ROOT = Path(__file__).resolve().parent
TESTSET = ROOT / "testset.json"
JUDGMENTS = ROOT / "judgments.json"
RESULTS = ROOT / "results"
TERMINAL = {"SUCCEEDED", "FAILED", "CHECK_FAILED", "REFUSED", "CANCELLED"}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", required=True)
    args = ap.parse_args()
    testset = json.loads(TESTSET.read_text(encoding="utf-8"))
    cases = {c["id"]: c for c in testset["cases"]}
    judgments = json.loads(JUDGMENTS.read_text(encoding="utf-8")) if JUDGMENTS.exists() else {}
    path = RESULTS / args.label / "results.json"
    payload = json.loads(path.read_text(encoding="utf-8"))
    rows = payload["cases"]
    for row in rows:
        case = cases[row["caseId"]]
        raw_path = RESULTS / args.label / row["raw"]
        raw = json.loads(raw_path.read_text(encoding="utf-8")) if raw_path.exists() else {}
        if case["category"] == "invalid":
            judged = checks.judge_case(case, {}, raw.get("httpStatus", 0), raw.get("response") or {})
        else:
            view = raw.get("finalView") or {}
            judged = checks.judge_case(case, view, raw.get("httpStatus", 0), None)
        human = (judgments.get(args.label) or {}).get(case["id"]) or {}
        usable = human.get("usable")
        row["autoPass"] = bool(judged["pass"])
        row["checks"] = judged.get("checks", {})
        row["failures"] = judged.get("failures", [])
        row["humanUsable"] = usable
        row["humanNote"] = human.get("note", "")
        if case["category"] == "invalid":
            row["finalPass"] = row["autoPass"]
            row["state"] = "PASS" if row["finalPass"] else "FAIL"
        elif usable is None:
            row["finalPass"] = False
            row["state"] = "NOT_EXECUTED"
        else:
            row["finalPass"] = row["autoPass"] and bool(usable)
            row["state"] = "PASS" if row["finalPass"] else "FAIL"
    passed = sum(1 for r in rows if r["state"] == "PASS")
    failed = sum(1 for r in rows if r["state"] == "FAIL")
    not_exec = sum(1 for r in rows if r["state"] == "NOT_EXECUTED")
    model_rows = [r for r in rows if r.get("status") in ("SUCCEEDED", "FAILED", "CHECK_FAILED")]
    elapsed_all = [r["elapsedMs"] for r in rows if r.get("elapsedMs")]
    elapsed_model = [r["elapsedMs"] for r in model_rows if r.get("elapsedMs")]
    s = payload["summary"]
    s.update({
        "total": len(rows), "passed": passed, "failed": failed, "notExecuted": not_exec,
        "passRate": round(passed / len(rows), 4) if rows else 0,
        "avgElapsedAllMs": int(statistics.mean(elapsed_all)) if elapsed_all else 0,
        "avgElapsedModelOnlyMs": int(statistics.mean(elapsed_model)) if elapsed_model else 0,
        "p95ElapsedMs": sorted(elapsed_all)[max(0, int(len(elapsed_all) * 0.95) - 1)] if elapsed_all else 0,
    })
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    lines = [f"# 评测结果：{args.label}", "",
             f"- 用例数：{len(rows)}；通过：{passed}；未通过：{failed}；未执行：{not_exec}；通过率：{s['passRate']}",
             f"- 平均端到端耗时（全部）：{s['avgElapsedAllMs']} ms；仅模型执行：{s['avgElapsedModelOnlyMs']} ms",
             "", "| 编号 | 类别 | 状态 | 类型 | 自动 | 人工 | 结论 | 耗时(ms) | 失败原因 |",
             "|---|---|---|---|---|---|---|---|---|"]
    for r in rows:
        lines.append(f"| {r['id']} | {r['category']} | {r['status'] or r['httpStatus']} | {r['requirementKind'] or '-'} | "
                     f"{'✓' if r['autoPass'] else '✗'} | {r['humanUsable'] if r['humanUsable'] is not None else '待填'} | "
                     f"{r['state']} | {r['elapsedMs']} | {'；'.join(r['failures'])[:80]} |")
    (RESULTS / args.label / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(json.dumps({k: s[k] for k in ("label", "total", "passed", "failed", "notExecuted", "passRate")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
