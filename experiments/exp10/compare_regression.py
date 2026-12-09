#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""对比实验9 第二轮与实验10 回归的 7 条受改动影响用例。"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ROUND2 = ROOT / "experiments" / "exp9" / "results" / "round2" / "results.json"
REG = ROOT / "experiments" / "exp9" / "results" / "exp10-regression" / "results.json"
REPEAT = ROOT / "experiments" / "exp9" / "results" / "exp10-regression-ev02" / "results.json"
OUT = ROOT / "experiments" / "exp10" / "results" / "regression_compare.json"

IDS = ["EV-01", "EV-02", "EV-11", "EV-13", "EV-17", "EV-19", "EV-20"]


def load(path):
    if not path.exists():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    return {row["caseId"]: row for row in data.get("rows", data.get("cases", []))}


def load_repeat(path):
    if not path.exists():
        return []
    data = json.loads(path.read_text(encoding="utf-8"))
    return data.get("cases", data.get("rows", []))


def main():
    old = load(ROUND2)
    new = load(REG)
    repeat = load_repeat(REPEAT)
    rows = []
    for case_id in IDS:
        before = old.get(case_id, {})
        after = new.get(case_id, {})
        failure = "；".join((after.get("failures") or [])[:1])
        same = bool(before.get("autoPass")) == bool(after.get("autoPass"))
        rows.append({
            "id": case_id,
            "title": after.get("title") or before.get("title"),
            "exp9Status": before.get("status") or f"HTTP {before.get('httpStatus')}",
            "exp9AutoPass": bool(before.get("autoPass")),
            "exp9HumanUsable": before.get("humanUsable"),
            "nowStatus": after.get("status") or f"HTTP {after.get('httpStatus')}",
            "nowAutoPass": bool(after.get("autoPass")),
            "nowElapsedMs": after.get("elapsedMs"),
            "failure": failure,
            "consistent": same,
        })
    payload = {
        "source": {
            "exp9Round2": str(ROUND2.relative_to(ROOT)).replace("\\", "/"),
            "exp10Regression": str(REG.relative_to(ROOT)).replace("\\", "/"),
            "exp10Repeat": str(REPEAT.relative_to(ROOT)).replace("\\", "/"),
        },
        "rows": rows,
        "repeatEv02": [{
            "run": value.get("id"),
            "status": value.get("status"),
            "autoPass": bool(value.get("autoPass")),
            "failure": "；".join((value.get("failures") or [])[:1]),
        } for value in repeat],
        "summary": {
            "total": len(rows),
            "consistent": sum(1 for row in rows if row["consistent"]),
            "difference": sum(1 for row in rows if not row["consistent"]),
        },
    }
    OUT.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    print("用例 | 实验9(round2) | 本次 | 一致 | 失败原因")
    for row in rows:
        print(f"{row['id']} | {row['exp9Status']}/{row['exp9AutoPass']} | "
              f"{row['nowStatus']}/{row['nowAutoPass']} | {row['consistent']} | {row['failure'][:60]}")
    print(f"一致 {payload['summary']['consistent']}/{payload['summary']['total']}")


if __name__ == "__main__":
    main()
