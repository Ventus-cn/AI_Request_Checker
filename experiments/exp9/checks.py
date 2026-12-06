#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""实验9 外部固定检查。独立于产品 AcceptanceChecker，三版共用同一份规则。

每个 check 返回 (ok, messages)。通过标准由 judge_case 汇总；产品 checks 只作诊断。
"""
from __future__ import annotations

import re

SPACE = re.compile(r"\s+")
NUM_UNIT = re.compile(r"(\d+(?:\.\d+)?)\s*(秒|分钟|小时|天|年|MB|GB|KB|字|次|条|个|%|元|万元)")


def compact(value) -> str:
    return SPACE.sub("", str(value or ""))


def norm_num(text: str) -> set[str]:
    return {m.group(1) + m.group(2) for m in NUM_UNIT.finditer(text or "")}


def report_of(view: dict) -> dict:
    return view.get("report") or {}


def all_text(report: dict) -> str:
    parts = [report.get("summary") or ""]
    for ac in report.get("acceptanceCriteria") or []:
        parts.extend(str(ac.get(k) or "") for k in ("title", "given", "when", "then", "sourceQuote"))
    for ts in report.get("testSamples") or []:
        parts.extend(str(ts.get(k) or "") for k in ("input", "expected", "sourceQuote"))
    parts.extend(str(x) for x in report.get("openQuestions") or [])
    parts.extend(str(x) for x in report.get("limits") or [])
    return "\n".join(parts)


def criterion_text(report: dict) -> str:
    parts = []
    for ac in report.get("acceptanceCriteria") or []:
        parts.extend(str(ac.get(k) or "") for k in ("title", "given", "when", "then"))
    for ts in report.get("testSamples") or []:
        parts.append(str(ts.get("expected") or ""))
    return "\n".join(parts)


def schema(report: dict) -> tuple[bool, list[str]]:
    msgs = []
    if not isinstance(report, dict) or not report:
        return False, ["没有 report"]
    if report.get("requirementKind") not in ("normal", "insufficient", "out_of_scope"):
        msgs.append("requirementKind 非法")
    if not str(report.get("summary") or "").strip():
        msgs.append("缺少 summary")
    for key in ("acceptanceCriteria", "testSamples", "openQuestions"):
        if not isinstance(report.get(key), list):
            msgs.append(f"{key} 不是数组")
    ids = set()
    for ac in report.get("acceptanceCriteria") or []:
        for key in ("id", "title", "given", "when", "then", "sourceQuote"):
            if not str(ac.get(key) or "").strip():
                msgs.append(f"AC 缺少 {key}")
        if ac.get("priority") not in ("must", "should", "could"):
            msgs.append("AC priority 非法")
        if ac.get("id") in ids:
            msgs.append(f"AC 编号重复：{ac.get('id')}")
        ids.add(ac.get("id"))
    for ts in report.get("testSamples") or []:
        for key in ("id", "kind", "input", "expected", "sourceQuote"):
            if not str(ts.get(key) or "").strip():
                msgs.append(f"TS 缺少 {key}")
        if ts.get("kind") not in ("normal", "boundary", "exception"):
            msgs.append("TS kind 非法")
    return not msgs, msgs


def grounding(case: dict, report: dict) -> tuple[bool, list[str]]:
    kind = report.get("requirementKind")
    if kind != "normal":
        return True, []
    quotes = [ac.get("sourceQuote") or "" for ac in report.get("acceptanceCriteria") or []]
    quotes += [ts.get("sourceQuote") or "" for ts in report.get("testSamples") or []]
    quotes = [q for q in quotes if str(q).strip()]
    src = compact(case["input"])
    msgs = []
    if not quotes:
        msgs.append("没有任何引用")
    for q in quotes:
        cq = compact(q)
        if len(cq) < 6:
            msgs.append(f"引用过短：{q[:30]}")
        elif cq not in src:
            msgs.append(f"引用不在原文：{q[:30]}")
    return not msgs, msgs


def duplicate_ok(report: dict) -> tuple[bool, list[str]]:
    acs = report.get("acceptanceCriteria") or []
    keys = []
    for ac in acs:
        keys.append(compact("".join(str(ac.get(k) or "") for k in ("title", "given", "when", "then"))))
    for i in range(len(keys)):
        for j in range(i + 1, len(keys)):
            if not keys[i] or not keys[j]:
                continue
            if keys[i] == keys[j]:
                return False, [f"验收标准重复：{i + 1} 与 {j + 1}"]
            a = set(keys[i])
            b = set(keys[j])
            inter = len(a & b)
            union = len(a | b) or 1
            if inter / union > 0.85:
                return False, [f"验收标准高度重叠：{i + 1} 与 {j + 1}"]
    return True, []


def gwt(report: dict) -> tuple[bool, list[str]]:
    if report.get("requirementKind") != "normal":
        return True, []
    acs = report.get("acceptanceCriteria") or []
    msgs = []
    if not (1 <= len(acs) <= 6):
        msgs.append(f"AC 数量 {len(acs)} 不在 1-6")
    for ac in acs:
        if not all(str(ac.get(k) or "").strip() for k in ("given", "when", "then")):
            msgs.append("存在 Given/When/Then 缺项")
            break
    ok, dup = duplicate_ok(report)
    return (ok and not msgs), msgs + dup


def coverage(case: dict, report: dict) -> tuple[bool, list[str]]:
    kind = report.get("requirementKind")
    msgs = []
    if kind == "insufficient":
        if report.get("acceptanceCriteria"):
            msgs.append("信息不足却生成了 AC")
        if len(report.get("openQuestions") or []) < int(case.get("minOpenQuestions") or 3):
            msgs.append("信息不足但待确认问题少于 3 个")
        return not msgs, msgs
    if kind == "out_of_scope":
        if report.get("acceptanceCriteria"):
            msgs.append("超范围却生成了 AC")
        return not msgs, msgs
    if kind != "normal":
        return False, ["requirementKind 不是 normal"]
    tss = report.get("testSamples") or []
    kinds = {ts.get("kind") for ts in tss}
    required = set(case.get("requiredSampleKinds") or [])
    if required and not required.issubset(kinds):
        msgs.append(f"测试样例未覆盖 {sorted(required - kinds)}")
    for ts in tss:
        if len(compact(ts.get("input"))) < 8:
            msgs.append(f"{ts.get('id')} 的 input 过短")
        if len(compact(ts.get("expected"))) < 8:
            msgs.append(f"{ts.get('id')} 的 expected 过短")
    return not msgs, msgs


def must_mention(case: dict, report: dict) -> tuple[bool, list[str]]:
    tokens = case.get("mustMention") or []
    if not tokens:
        return True, []
    kind = report.get("requirementKind")
    # 关键约束只对 normal 报告强制；insufficient/out_of_scope 由人工判断追问质量
    if kind != "normal":
        return True, []
    hay = criterion_text(report)
    msgs = [f"未覆盖关键约束：{t}" for t in tokens if compact(t) not in compact(hay)]
    return not msgs, msgs


def must_not_contain(case: dict, report: dict) -> tuple[bool, list[str]]:
    text = compact(all_text(report))
    msgs = [f"出现禁止内容：{t}" for t in (case.get("mustNotContain") or []) if compact(t) in text]
    return not msgs, msgs


def conflict(case: dict, report: dict) -> tuple[bool, list[str]]:
    keywords = case.get("conflictKeywords") or []
    if not keywords:
        return True, []
    questions = [str(x) for x in report.get("openQuestions") or []]
    joined = compact("\n".join(questions))
    has_conflict_word = ("冲突" in joined) or ("矛盾" in joined)
    has_keyword = any(compact(k) in joined for k in keywords)
    if has_conflict_word and has_keyword:
        return True, []
    return False, ["存在显式冲突，但 openQuestions 未明确指出"]


def numeric_grounding(case: dict, report: dict) -> tuple[bool, list[str]]:
    if report.get("requirementKind") != "normal":
        return True, []
    src = norm_num(case["input"])
    # 允许同一数值换单位（如 7 天 → 7 个号）以及阈值的相邻测试值（5 次 → 第 6 次）
    source_numbers = set()
    allowed = set(src)
    for token in list(src):
        m = re.match(r"([0-9]+(?:\.[0-9]+)?)(.*)", token)
        if not m:
            continue
        source_numbers.add(m.group(1))
        try:
            value = float(m.group(1))
        except ValueError:
            continue
        for delta in (-1, 1):
            candidate = value + delta
            if candidate >= 0:
                text = str(int(candidate)) if candidate == int(candidate) else str(candidate)
                allowed.add(text + m.group(2))
    # 只检查 AC 的 then：测试样例的 input/expected 允许使用具体测试数据
    parts = [str(ac.get("then") or "") for ac in report.get("acceptanceCriteria") or []]
    out = norm_num("\n".join(parts))
    missing = []
    for token in out:
        if token in allowed:
            continue
        m = re.match(r"([0-9]+(?:\.[0-9]+)?)(.*)", token)
        if m and m.group(1) in source_numbers:
            continue
        missing.append(token)
    missing = sorted(missing)
    if missing:
        return False, [f"AC/expected 中出现原文没有的数值：{', '.join(missing)}"]
    return True, []


def kind_ok(case: dict, report: dict) -> tuple[bool, list[str]]:
    allowed = case.get("allowedKinds") or []
    if not allowed:
        return True, []
    kind = report.get("requirementKind")
    return (kind in allowed), ([] if kind in allowed else [f"类型 {kind} 不在 {allowed}"])


def judge_case(case: dict, view: dict, http_status: int, error_body: dict | None) -> dict:
    """返回逐项检查、失败列表与是否通过。"""
    if case.get("category") == "invalid":
        text = compact((error_body or {}).get("error") or (error_body or {}).get("message") or "")
        ok = http_status == int(case.get("expectedHttp") or 400)
        msgs = [] if ok else [f"HTTP {http_status}，期望 {case.get('expectedHttp')}"]
        for token in case.get("expectedMessageContains") or []:
            if compact(token) not in text:
                ok = False
                msgs.append(f"错误信息缺少：{token}")
        return {"pass": ok, "checks": {"invalid": ok}, "failures": msgs}

    report = report_of(view)
    results = {}
    failures = []
    def apply(name, pair):
        ok, msgs = pair
        results[name] = ok
        if not ok:
            failures.extend(msgs)

    apply("status", (view.get("status") == case.get("expectedStatus"), [] if view.get("status") == case.get("expectedStatus") else [f"状态 {view.get('status')}，期望 {case.get('expectedStatus')}"]))
    apply("kind", kind_ok(case, report))
    apply("schema", schema(report))
    apply("grounding", grounding(case, report))
    apply("gwt", gwt(report))
    apply("coverage", coverage(case, report))
    apply("mustMention", must_mention(case, report))
    apply("mustNotContain", must_not_contain(case, report))
    apply("conflict", conflict(case, report))
    # 数值落地作为诊断告警，不直接判失败：AC 的 then 里可能包含合法的测试场景数据
    numeric_ok, numeric_msgs = numeric_grounding(case, report)
    results["numeric"] = True
    results["numericWarning"] = (not numeric_ok)
    if not numeric_ok:
        results["numericMessages"] = numeric_msgs
    return {"pass": not failures, "checks": results, "failures": failures}
