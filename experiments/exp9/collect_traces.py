#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按 taskId 从后端运行日志中收集 Trace，复制到 results/<label>/traces。"""
from __future__ import annotations

import argparse
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RESULTS = ROOT / "results"
LOG_DIR = ROOT.parent.parent / "backend" / "logs" / "acceptance-runs"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", required=True)
    ap.add_argument("--log-dir", default=str(LOG_DIR))
    args = ap.parse_args()
    out = RESULTS / args.label
    traces = out / "traces"
    traces.mkdir(parents=True, exist_ok=True)
    data = json.loads((out / "results.json").read_text(encoding="utf-8"))
    index = {}
    for row in data["cases"]:
        task_id = row.get("taskId")
        if not task_id:
            continue
        found = []
        for path in Path(args.log_dir).glob(f"*{task_id}*"):
            target = traces / f"{row['id'].replace('#', '-')}-{path.name}"
            shutil.copy2(path, target)
            found.append(str(target.relative_to(ROOT)))
        if not found:
            # 日志文件名是 runId，不一定含 taskId；退化为扫描内容
            for path in Path(args.log_dir).glob("*.jsonl"):
                try:
                    if task_id in path.read_text(encoding="utf-8", errors="ignore"):
                        target = traces / f"{row['id'].replace('#', '-')}-{path.name}"
                        shutil.copy2(path, target)
                        found.append(str(target.relative_to(ROOT)))
                except OSError:
                    continue
        row["trace"] = found[0] if found else None
        row["traceMissing"] = not found
        index[row["id"]] = found
    (out / "results.json").write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    (out / "trace-index.json").write_text(json.dumps(index, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"label": args.label, "cases": len(data["cases"]), "missing": sum(1 for r in data["cases"] if r.get("traceMissing"))}, ensure_ascii=False))


if __name__ == "__main__":
    main()
