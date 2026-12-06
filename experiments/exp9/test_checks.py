#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""checks.py 的固定样例测试。"""
import checks

INPUT = "用户可以上传 DOCX 或 PDF 文件，单个文件不超过 10MB，解析时间不超过 60 秒。超过 10MB 时提示原因并拒绝上传。"


def report(**kw):
    base = {
        "requirementKind": "normal", "summary": "ok",
        "acceptanceCriteria": [
            {"id": "AC-1", "title": "大小校验", "given": "已登录", "when": "上传 11MB 文件",
             "then": "提示超过 10MB 并拒绝", "sourceQuote": "超过 10MB 时提示原因并拒绝上传", "priority": "must"}],
        "testSamples": [
            {"id": "TS-1", "kind": "normal", "input": "上传一个 5MB 的 PDF 文件", "expected": "解析成功并在 60 秒内返回", "sourceQuote": "用户可以上传 DOCX 或 PDF 文件"},
            {"id": "TS-2", "kind": "boundary", "input": "上传一个恰好 10MB 的文件", "expected": "接受上传并在 60 秒内解析", "sourceQuote": "单个文件不超过 10MB"},
            {"id": "TS-3", "kind": "exception", "input": "上传一个 11MB 的文件", "expected": "提示原因并拒绝上传", "sourceQuote": "超过 10MB 时提示原因并拒绝上传"}],
        "openQuestions": [], "limits": []}
    base.update(kw)
    return base


def case(**kw):
    base = {"id": "T-1", "category": "normal", "input": INPUT, "allowedKinds": ["normal"],
            "expectedStatus": "SUCCEEDED", "mustMention": ["10MB", "60"], "minCriteria": 1,
            "maxCriteria": 6, "requiredSampleKinds": ["normal", "boundary", "exception"],
            "minOpenQuestions": 0, "conflictKeywords": []}
    base.update(kw)
    return base


def main():
    ok = checks.judge_case(case(), {"status": "SUCCEEDED", "report": report()}, 202, None)
    assert ok["pass"], ok
    bad = report()
    bad["acceptanceCriteria"][0]["sourceQuote"] = "原文没有这句话"
    fail = checks.judge_case(case(), {"status": "SUCCEEDED", "report": bad}, 202, None)
    assert not fail["pass"] and not fail["checks"]["grounding"], fail
    invalid = checks.judge_case({"category": "invalid", "expectedHttp": 400, "expectedMessageContains": ["不能为空"]},
                                {}, 400, {"error": "需求文本不能为空"})
    assert invalid["pass"], invalid
    conflict_case = case(conflictKeywords=["只读", "修改"], minOpenQuestions=1)
    conflict_report = report(openQuestions=["请确认角色冲突：只读成员能否修改？"])
    assert checks.judge_case(conflict_case, {"status": "SUCCEEDED", "report": conflict_report}, 202, None)["pass"]
    bad_conflict = report(openQuestions=[])
    assert not checks.judge_case(conflict_case, {"status": "SUCCEEDED", "report": bad_conflict}, 202, None)["pass"]
    print("checks tests passed")


if __name__ == "__main__":
    main()
