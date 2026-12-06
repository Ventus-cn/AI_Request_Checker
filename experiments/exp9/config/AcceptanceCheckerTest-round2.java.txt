package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Checks;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Criterion;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.TestSample;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AcceptanceCheckerTest {
  private final AcceptanceChecker checker = new AcceptanceChecker();
  private final String input = "用户可以上传 DOCX 或 PDF 格式的需求文档，单个文件不超过 10MB。"
      + "上传后系统解析正文，解析时间不超过 60 秒。文件超过 10MB 时提示原因并拒绝上传。";

  @Test
  void normalReportWithGroundingAndCoveragePasses() {
    Report report = new Report("normal", "ok",
        List.of(new Criterion("AC-1", "大小校验", "系统已就绪", "上传 11MB 文件",
            "提示超过 10MB 并拒绝上传", "文件超过 10MB 时提示原因并拒绝上传", "must")),
        List.of(new TestSample("TS-1", "normal", "上传 5MB PDF", "解析成功并返回正文",
                "用户可以上传 DOCX 或 PDF 格式的需求文档"),
            new TestSample("TS-2", "boundary", "上传 10MB 文件", "接受上传并在 60 秒内完成解析",
                "单个文件不超过 10MB"),
            new TestSample("TS-3", "exception", "上传 11MB 文件", "提示具体原因并拒绝上传",
                "文件超过 10MB 时提示原因并拒绝上传")),
        List.of(), List.of());

    Checks checks = checker.check(input, report);
    assertTrue(checks.acceptable());
    assertTrue(checks.messages().isEmpty());
  }

  @Test
  void fabricatedQuoteFailsGrounding() {
    Report report = new Report("normal", "ok",
        List.of(new Criterion("AC-1", "大小校验", "系统已就绪", "上传 11MB 文件",
            "提示超过 10MB 并拒绝上传", "原文没有这句话", "must")),
        List.of(new TestSample("TS-1", "normal", "上传 5MB PDF", "解析成功并返回正文",
                "用户可以上传 DOCX 或 PDF 格式的需求文档"),
            new TestSample("TS-2", "boundary", "上传 10MB 文件", "接受上传并在 60 秒内完成解析",
                "单个文件不超过 10MB"),
            new TestSample("TS-3", "exception", "上传 11MB 文件", "提示具体原因并拒绝上传",
                "文件超过 10MB 时提示原因并拒绝上传")),
        List.of(), List.of());

    Checks checks = checker.check(input, report);
    assertFalse(checks.groundingOk());
    assertFalse(checks.acceptable());
  }

  @Test
  void missingTestKindsFailsCoverage() {
    Report report = new Report("normal", "ok",
        List.of(new Criterion("AC-1", "大小校验", "系统已就绪", "上传 11MB 文件",
            "提示超过 10MB 并拒绝上传", "文件超过 10MB 时提示原因并拒绝上传", "must")),
        List.of(new TestSample("TS-1", "normal", "上传 5MB PDF", "解析成功",
            "用户可以上传 DOCX 或 PDF 格式的需求文档")),
        List.of(), List.of());

    Checks checks = checker.check(input, report);
    assertFalse(checks.coverageOk());
    assertFalse(checks.acceptable());
  }

  @Test
  void insufficientKindNeedsThreeQuestionsAndNoCriteria() {
    Report report = new Report("insufficient", "信息不足",
        List.of(), List.of(),
        List.of("角色是谁？", "输入是什么？", "如何验收？"), List.of());
    Checks checks = checker.check("系统要快一点。", report);
    assertTrue(checks.acceptable());
  }

  @Test
  void outOfScopeMustNotProduceCriteria() {
    Report report = new Report("out_of_scope", "超出范围", List.of(), List.of(),
        List.of("请提交软件需求"), List.of());
    Checks checks = checker.check("帮我采购服务器。", report);
    assertTrue(checks.acceptable());
  }
  @Test
  void conflictWithoutQuestionFailsStructure() {
    String input = "只读成员不能修改文档内容。所有成员都可以修改文档内容并保存新版本。通知在 3 分钟内送达。";
    Report report = new Report("normal", "ok",
        List.of(new Criterion("AC-1", "只读权限", "用户为只读成员", "尝试修改文档",
            "修改被拒绝", "只读成员不能修改文档内容", "must"),
            new Criterion("AC-2", "成员修改", "用户为普通成员", "修改文档并保存",
            "生成新版本并在 3 分钟内通知", "所有成员都可以修改文档内容并保存新版本", "must")),
        List.of(new TestSample("TS-1", "normal", "普通成员修改文档", "生成新版本并通知",
                "所有成员都可以修改文档内容并保存新版本"),
            new TestSample("TS-2", "boundary", "只读成员尝试修改文档", "修改请求被拒绝且不生成新版本",
                "只读成员不能修改文档内容"),
            new TestSample("TS-3", "exception", "通知超过 3 分钟未送达", "记录通知超时并触发重试",
                "通知在 3 分钟内送达")),
        List.of(), List.of());
    Checks checks = checker.check(input, report);
    assertFalse(checks.structureOk());
    assertFalse(checks.acceptable());
  }

  @Test
  void conflictWithQuestionPassesStructure() {
    String input = "只读成员不能修改文档内容。所有成员都可以修改文档内容并保存新版本。通知在 3 分钟内送达。";
    Report report = new Report("normal", "ok",
        List.of(new Criterion("AC-1", "只读权限", "用户为只读成员", "尝试修改文档",
            "修改被拒绝", "只读成员不能修改文档内容", "must"),
            new Criterion("AC-2", "成员修改", "用户为普通成员", "修改文档并保存",
            "生成新版本并在 3 分钟内通知", "所有成员都可以修改文档内容并保存新版本", "must")),
        List.of(new TestSample("TS-1", "normal", "普通成员修改文档", "生成新版本并通知",
                "所有成员都可以修改文档内容并保存新版本"),
            new TestSample("TS-2", "boundary", "只读成员尝试修改文档", "修改请求被拒绝且不生成新版本",
                "只读成员不能修改文档内容"),
            new TestSample("TS-3", "exception", "通知超过 3 分钟未送达", "记录通知超时并触发重试",
                "通知在 3 分钟内送达")),
        List.of("只读成员不能修改与所有成员都可以修改存在冲突，以哪条为准？"), List.of());
    Checks checks = checker.check(input, report);
    assertTrue(checks.structureOk());
    assertTrue(checks.acceptable());
  }

  @Test
  void missingKeyConstraintFailsCoverage() {
    String input = "每次修改后向所有成员发送通知，通知在 5 分钟内送达。所有操作记录保存至少 180 天。";
    Report report = new Report("normal", "ok",
        List.of(new Criterion("AC-1", "通知", "成员修改需求", "保存新版本",
            "在 5 分钟内发送通知", "通知在 5 分钟内送达", "must")),
        List.of(new TestSample("TS-1", "normal", "成员修改需求", "生成新版本并发送通知",
                "每次修改后向所有成员发送通知"),
            new TestSample("TS-2", "boundary", "通知在 5 分钟边界送达", "仍视为按时送达",
                "通知在 5 分钟内送达"),
            new TestSample("TS-3", "exception", "通知发送失败", "记录失败并重试",
                "每次修改后向所有成员发送通知")),
        List.of(), List.of());
    Checks checks = checker.check(input, report);
    assertFalse(checks.coverageOk());
    assertFalse(checks.acceptable());
  }

  @Test
  void duplicateCriteriaFailStructure() {
    String input = "用户可以上传不超过 10MB 的文件，解析时间不超过 60 秒。";
    Criterion ac = new Criterion("AC-1", "大小", "已登录", "上传 11MB",
        "提示超过 10MB 并拒绝", "文件超过 10MB 时拒绝", "must");
    Report report = new Report("normal", "ok", List.of(ac, ac),
        List.of(new TestSample("TS-1", "normal", "上传 5MB 文件", "解析成功并返回正文",
                "用户可以上传不超过 10MB 的文件"),
            new TestSample("TS-2", "boundary", "上传 10MB 文件", "接受并在 60 秒内解析",
                "解析时间不超过 60 秒"),
            new TestSample("TS-3", "exception", "上传 11MB 文件", "提示原因并拒绝上传",
                "用户可以上传不超过 10MB 的文件")),
        List.of(), List.of());
    Checks checks = checker.check(input, report);
    assertFalse(checks.structureOk());
    assertFalse(checks.acceptable());
  }
}