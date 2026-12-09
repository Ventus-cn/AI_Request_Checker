# -*- coding: utf-8 -*-
"""用当前 checks.py 重判基线/第一轮/第二轮的 raw，验证判断尺度未变（只读，不写回）。"""
import sys, io, json
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')
sys.dont_write_bytecode = True
from pathlib import Path
import checks

ROOT = Path(r"D:\deepseek harness workspace\AI_Request_check\experiments\exp9")
testset = json.loads((ROOT/"testset.json").read_text(encoding="utf-8"))
cases = {c["id"]: c for c in testset["cases"]}
judgments = json.loads((ROOT/"judgments.json").read_text(encoding="utf-8"))

for label in ("baseline","round1","round2"):
    res = json.loads((ROOT/"results"/label/"results.json").read_text(encoding="utf-8"))
    diff = []
    passed = 0
    for row in res["cases"]:
        case = cases[row["caseId"]]
        raw = json.loads((ROOT/"results"/label/row["raw"]).read_text(encoding="utf-8"))
        if case["category"] == "invalid":
            judged = checks.judge_case(case, {}, raw.get("httpStatus",0), raw.get("response") or {})
        else:
            judged = checks.judge_case(case, raw.get("finalView") or {}, raw.get("httpStatus",0), None)
        auto = bool(judged["pass"])
        human = (judgments.get(label) or {}).get(case["id"]) or {}
        usable = human.get("usable")
        final = auto if case["category"]=="invalid" else (auto and bool(usable) if usable is not None else None)
        if final: passed += 1
        if auto != row["autoPass"]:
            diff.append((row["caseId"], row["autoPass"], auto))
    print(label, "recorded_passed=", res["summary"]["passed"], "rejudge_passed=", passed, "autoPass diffs=", diff)
