#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""实验9 评测脚本：对实验8 的验收标准任务接口跑固定测试集。

用法：
  python run_eval.py --label baseline
  python run_eval.py --label round1
  python run_eval.py --label stability-baseline --only EV-01,EV-13,EV-10 --repeat 3
"""
from __future__ import annotations

import argparse
import json
import statistics
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

import checks

ROOT = Path(__file__).resolve().parent
TESTSET = ROOT / "testset.json"
JUDGMENTS = ROOT / "judgments.json"
RESULTS = ROOT / "results"
TERMINAL = {"SUCCEEDED", "FAILED", "CHECK_FAILED", "REFUSED", "CANCELLED"}
PRICE_INPUT = 0.0008
PRICE_OUTPUT = 0.002


def http_json(method: str, url: str, payload: dict | None = None, timeout: int = 30):
    data = None if payload is None else json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(url, data=data, method=method,
                                 headers={"Content-Type": "application/json; charset=utf-8"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read().decode("utf-8", "replace")
            return resp.status, json.loads(body) if body.strip() else {}
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(body)
        except json.JSONDecodeError:
            return e.code, {"error": body}


def load_judgments():
    if not JUDGMENTS.exists():
        return {}
    return json.loads(JUDGMENTS.read_text(encoding="utf-8"))


def run_case(case: dict, base: str, timeout_s: int) -> dict:
    started = time.time()
    payload = {"text": case["input"], "promptVersion": "revised", "mode": "model"}
    status, body = http_json("POST", f"{base}/api/acceptance/tasks", payload, timeout=30)
    raw = {"request": payload, "httpStatus": status, "response": body}
    if case.get("category") == "invalid":
        elapsed = int((time.time() - started) * 1000)
        judged = checks.judge_case(case, {}, status, body)
        raw["elapsedMs"] = elapsed
        return {"case": case, "view": None, "raw": raw, "judged": judged, "elapsedMs": elapsed,
                "error": (body or {}).get("error") if isinstance(body, dict) else None}

    if status not in (200, 202) or not isinstance(body, dict) or not body.get("taskId"):
        elapsed = int((time.time() - started) * 1000)
        judged = {"pass": False, "checks": {}, "failures": [f"提交失败 HTTP {status}: {body}"]}
        return {"case": case, "view": None, "raw": raw, "judged": judged, "elapsedMs": elapsed,
                "error": str(body)[:300]}

    task_id = body["taskId"]
    duplicate = bool(body.get("duplicate"))
    view = body
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        if view.get("status") in TERMINAL:
            break
        time.sleep(1.0)
        st, body2 = http_json("GET", f"{base}/api/acceptance/tasks/{task_id}", timeout=30)
        if st == 200 and isinstance(body2, dict):
            view = body2
    elapsed = int((time.time() - started) * 1000)
    raw["duplicate"] = duplicate
    raw["taskId"] = task_id
    raw["finalView"] = view
    raw["elapsedMs"] = elapsed
    judged = checks.judge_case(case, view, status, None)
    if view.get("status") not in TERMINAL:
        judged["pass"] = False
        judged.setdefault("failures", []).append(f"轮询超时，最后状态 {view.get('status')}")
    return {"case": case, "view": view, "raw": raw, "judged": judged, "elapsedMs": elapsed,
            "error": view.get("errorMessage")}


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser()
    parser.add_argument("--label", required=True)
    parser.add_argument("--base-url", default="http://127.0.0.1:8080")
    parser.add_argument("--only", default="")
    parser.add_argument("--repeat", type=int, default=1)
    parser.add_argument("--resume", action="store_true")
    parser.add_argument("--timeout", type=int, default=180)
    args = parser.parse_args()

    testset = json.loads(TESTSET.read_text(encoding="utf-8"))
    cases = testset["cases"]
    if args.only:
        wanted = {x.strip() for x in args.only.split(",") if x.strip()}
        cases = [c for c in cases if c["id"] in wanted]
    if not cases:
        print("没有匹配的用例")
        return 2

    judgments = load_judgments()
    out_dir = RESULTS / args.label
    raw_dir = out_dir / "raw"
    raw_dir.mkdir(parents=True, exist_ok=True)
    results_path = out_dir / "results.json"
    existing = {}
    if args.resume and results_path.exists():
        old = json.loads(results_path.read_text(encoding="utf-8"))
        existing = {r["id"]: r for r in old.get("cases", [])}

    rows = []
    started_at = datetime.now().isoformat(timespec="seconds")
    for case in cases:
        for rep in range(1, args.repeat + 1):
            key = case["id"] if args.repeat == 1 else f"{case['id']}#{rep}"
            if args.resume and key in existing:
                rows.append(existing[key])
                print("skip", key)
                continue
            print("run", key, "...", flush=True)
            try:
                result = run_case(case, args.base_url, args.timeout)
            except Exception as e:
                result = {"case": case, "view": None, "raw": {"error": repr(e)},
                          "judged": {"pass": False, "checks": {}, "failures": [f"异常：{e}"]},
                          "elapsedMs": 0, "error": repr(e)}
            view = result.get("view") or {}
            report = view.get("report") or {}
            human = (judgments.get(args.label) or {}).get(case["id"]) or {}
            usable = human.get("usable")
            auto_pass = bool(result["judged"]["pass"])
            if case.get("category") == "invalid":
                final_pass = auto_pass
                state = "PASS" if final_pass else "FAIL"
            elif usable is None:
                final_pass = False
                state = "NOT_EXECUTED"
            else:
                final_pass = auto_pass and bool(usable)
                state = "PASS" if final_pass else "FAIL"
            row = {
                "id": key,
                "caseId": case["id"],
                "repeat": rep,
                "category": case["category"],
                "title": case["title"],
                "input": case["input"],
                "taskId": view.get("taskId") or (result["raw"].get("taskId") if isinstance(result.get("raw"), dict) else None),
                "httpStatus": result["raw"].get("httpStatus"),
                "status": view.get("status"),
                "requirementKind": report.get("requirementKind"),
                "durationMs": view.get("durationMs"),
                "elapsedMs": result["elapsedMs"],
                "attempts": view.get("attempts"),
                "promptTokens": view.get("promptTokens") or 0,
                "completionTokens": view.get("completionTokens") or 0,
                "errorCode": view.get("errorCode"),
                "error": result.get("error"),
                "autoPass": auto_pass,
                "humanUsable": usable,
                "humanNote": human.get("note", ""),
                "finalPass": final_pass,
                "state": state,
                "checks": result["judged"].get("checks", {}),
                "failures": result["judged"].get("failures", []),
                "raw": f"raw/{key.replace('#', '-')}.json",
            }
            (raw_dir / f"{key.replace('#', '-')}.json").write_text(
                json.dumps(result["raw"], ensure_ascii=False, indent=2), encoding="utf-8")
            rows.append(row)
            print(f"  -> {row['status'] or row['httpStatus']} auto={auto_pass} human={usable} pass={final_pass}", flush=True)

    passed = sum(1 for r in rows if r["state"] == "PASS")
    failed = sum(1 for r in rows if r["state"] == "FAIL")
    not_exec = sum(1 for r in rows if r["state"] == "NOT_EXECUTED")
    model_rows = [r for r in rows if r.get("status") in ("SUCCEEDED", "FAILED", "CHECK_FAILED")]
    elapsed_all = [r["elapsedMs"] for r in rows if r.get("elapsedMs")]
    elapsed_model = [r["elapsedMs"] for r in model_rows if r.get("elapsedMs")]
    prompt_tokens = sum(int(r.get("promptTokens") or 0) for r in rows)
    completion_tokens = sum(int(r.get("completionTokens") or 0) for r in rows)
    calls = sum(int(r.get("attempts") or 0) for r in rows)
    total = len(rows)
    summary = {
        "label": args.label,
        "startedAt": started_at,
        "finishedAt": datetime.now().isoformat(timespec="seconds"),
        "baseUrl": args.base_url,
        "total": total,
        "passed": passed,
        "failed": failed,
        "notExecuted": not_exec,
        "passRate": round(passed / total, 4) if total else 0,
        "avgElapsedAllMs": int(statistics.mean(elapsed_all)) if elapsed_all else 0,
        "avgElapsedModelOnlyMs": int(statistics.mean(elapsed_model)) if elapsed_model else 0,
        "p95ElapsedMs": sorted(elapsed_all)[max(0, int(len(elapsed_all) * 0.95) - 1)] if elapsed_all else 0,
        "promptTokens": prompt_tokens,
        "completionTokens": completion_tokens,
        "totalTokens": prompt_tokens + completion_tokens,
        "modelCalls": calls,
        "estimatedCostCny": round(prompt_tokens / 1000 * PRICE_INPUT + completion_tokens / 1000 * PRICE_OUTPUT, 4),
        "repeat": args.repeat,
        "testsetSha256": __import__("hashlib").sha256(TESTSET.read_bytes()).hexdigest(),
        "checksSha256": __import__("hashlib").sha256((ROOT / "checks.py").read_bytes()).hexdigest(),
    }
    payload = {"summary": summary, "cases": rows}
    results_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")

    lines = [f"# 评测结果：{args.label}", "",
             f"- 用例数：{total}；通过：{passed}；未通过：{failed}；未执行：{not_exec}；通过率：{summary['passRate']}",
             f"- 平均端到端耗时（全部）：{summary['avgElapsedAllMs']} ms；仅模型执行：{summary['avgElapsedModelOnlyMs']} ms",
             f"- Token：{summary['totalTokens']}；模型调用次数：{calls}；估算费用：¥{summary['estimatedCostCny']}",
             "", "| 编号 | 类别 | 状态 | 类型 | 自动 | 人工 | 结论 | 耗时(ms) | 失败原因 |",
             "|---|---|---|---|---|---|---|---|---|"]
    for r in rows:
        lines.append(f"| {r['id']} | {r['category']} | {r['status'] or r['httpStatus']} | {r['requirementKind'] or '-'} | "
                     f"{'✓' if r['autoPass'] else '✗'} | {r['humanUsable'] if r['humanUsable'] is not None else '待填'} | "
                     f"{r['state']} | {r['elapsedMs']} | {'；'.join(r['failures'])[:80]} |")
    (out_dir / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
