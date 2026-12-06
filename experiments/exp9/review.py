#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""导出给人看的紧凑结果，便于人工判断与报告引用。"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RESULTS = ROOT / "results"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", required=True)
    args = ap.parse_args()
    data = json.loads((RESULTS / args.label / "results.json").read_text(encoding="utf-8"))
    lines = [f"# {args.label} 人工复核", ""]
    for row in data["cases"]:
        lines.append(f"## {row['id']} {row['title']}")
        lines.append(f"- 状态：{row.get('status') or row.get('httpStatus')}；类型：{row.get('requirementKind')}；"
                     f"自动：{'通过' if row['autoPass'] else '未通过'}；人工：{row.get('humanUsable')}；结论：{row['state']}")
        if row.get("failures"):
            lines.append(f"- 失败项：{'；'.join(row['failures'])}")
        raw_path = RESULTS / args.label / row["raw"]
        if raw_path.exists():
            raw = json.loads(raw_path.read_text(encoding="utf-8"))
            view = raw.get("finalView") or {}
            report = view.get("report") or {}
            if report:
                lines.append(f"- 摘要：{report.get('summary')}")
                for ac in report.get("acceptanceCriteria") or []:
                    lines.append(f"  - {ac.get('id')} {ac.get('title')}｜Given {ac.get('given')}｜When {ac.get('when')}｜Then {ac.get('then')}")
                for ts in report.get("testSamples") or []:
                    lines.append(f"  - {ts.get('id')} [{ts.get('kind')}] {ts.get('input')} → {ts.get('expected')}")
                for q in report.get("openQuestions") or []:
                    lines.append(f"  - 待确认：{q}")
        lines.append("")
    out = RESULTS / args.label / "review.md"
    out.write_text("\n".join(lines), encoding="utf-8")
    print(out, len(lines))


if __name__ == "__main__":
    main()
