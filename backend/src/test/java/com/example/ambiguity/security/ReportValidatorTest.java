package com.example.ambiguity.security;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReportValidatorTest {
  private static final String INPUT = "用户登录后可以提交预约，管理员只能查看本部门数据，提交后系统返回预约状态。";

  @Test
  void acceptsCompleteReport() {
    assertDoesNotThrow(() -> ReportValidator.validate(report("AC-1", "high", "管理员只能查看本部门数据"), INPUT));
  }

  @Test
  void rejectsMissingRequiredField() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");
    issue(report).remove("id");
    ReportValidator.InvalidReportException error = assertThrows(ReportValidator.InvalidReportException.class,
        () -> ReportValidator.validate(report, INPUT));
    assertTrue(error.getMessage().contains("id"));
  }

  @Test
  void rejectsInvalidSeverity() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");
    issue(report).put("severity", "critical");
    ReportValidator.InvalidReportException error = assertThrows(ReportValidator.InvalidReportException.class,
        () -> ReportValidator.validate(report, INPUT));
    assertTrue(error.getMessage().contains("severity"));
  }

  @Test
  void rejectsCountsMismatch() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");
    report.put("counts", Map.of("high", 0, "medium", 0, "low", 0));
    ReportValidator.InvalidReportException error = assertThrows(ReportValidator.InvalidReportException.class,
        () -> ReportValidator.validate(report, INPUT));
    assertTrue(error.getMessage().contains("counts"));
  }

  @Test
  void rejectsQuoteNotInInput() {
    Map<String, Object> report = report("AC-1", "high", "原文中并不存在的引用");
    ReportValidator.InvalidReportException error = assertThrows(ReportValidator.InvalidReportException.class,
        () -> ReportValidator.validate(report, INPUT));
    assertTrue(error.getMessage().contains("quote"));
  }

  @Test
  void acceptsQuoteTrimmedWithEllipsis() {
    Map<String, Object> report = report("AC-1", "low", INPUT.substring(0, 18) + "…");
    assertDoesNotThrow(() -> ReportValidator.validate(report, INPUT));
  }

  @Test
  void acceptsQuoteJoinedAcrossWordTableCells() {
    String tableText = "| BR-10\n | 开场前 2 小时截止取消，逾期不可取消\n | 取消\n | \nBR-11\n | 其他规则\n | 预约\n |";
    Map<String, Object> report = report("AC-1", "medium", "BR-10 开场前 2 小时截止取消，逾期不可取消");
    assertDoesNotThrow(() -> ReportValidator.validate(report, tableText));
  }

  @Test
  void acceptsQuoteWhenTableCategoryColumnWasSkipped() {
    String tableText = "NFR-13\n | 定时任务\n | 成团截止、爽约判定、超时释放、开场提醒、暂停到期、软锁失效、补审提醒等任务须幂等、可重试、失败告警，延迟超过 5 分钟视为异常\n |";
    String quote = "NFR-13 成团截止、爽约判定、超时释放、开场提醒、暂停到期、软锁失效、补审提醒等任务须幂等、可重试、失败告警，延迟超过 5 分钟视为异常";
    Map<String, Object> report = report("AC-1", "medium", quote);
    assertDoesNotThrow(() -> ReportValidator.validate(report, tableText));
  }

  @Test
  void acceptsQuoteJoiningTwoVerbatimTableFragments() {
    String tableText = "BR-08\n | 每人每周最多 5 次，拼场加入计入次数\n | 额度\n | \nA-01\n | 参与拼场（加入他人预约）同样消耗每周 5 次额度\n | 假设\n |";
    String quote = "BR-08 每人每周最多 5 次，拼场加入计入次数；A-01 参与拼场（加入他人预约）同样消耗每周 5 次额度";
    Map<String, Object> report = report("AC-1", "medium", quote);
    assertDoesNotThrow(() -> ReportValidator.validate(report, tableText));
  }

  @Test
  void rejectsMissingCounts() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");
    report.remove("counts");
    assertThrows(ReportValidator.InvalidReportException.class, () -> ReportValidator.validate(report, INPUT));
  }

  /** 模型自报的 counts 算错时由程序按问题明细重算，不让界面数字与发现项对不上。 */
  @Test
  void recalculatesWrongCountsInsteadOfFailing() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");
    report.put("counts", Map.of("high", 4, "medium", 5, "low", 1));
    report.put("riskLevel", "low");

    assertTrue(ReportValidator.normalizeStats(report));
    assertEquals(Map.of("high", 1, "medium", 0, "low", 0), report.get("counts"));
    assertEquals("high", report.get("riskLevel"), "存在高风险时不能仍报低风险");
    assertEquals(true, report.get("statsRecalculated"));
    assertDoesNotThrow(() -> ReportValidator.validate(report, INPUT));
  }

  @Test
  void keepsConsistentStatsUntouched() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");

    assertFalse(ReportValidator.normalizeStats(report));
    assertFalse(report.containsKey("statsRecalculated"));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> issue(Map<String, Object> report) {
    return (Map<String, Object>) ((List<?>) report.get("issues")).get(0);
  }

  private static Map<String, Object> report(String id, String severity, String quote) {
    Map<String, Object> issue = new LinkedHashMap<>();
    issue.put("id", id);
    issue.put("type", "permission");
    issue.put("severity", severity);
    issue.put("quote", quote);
    issue.put("location", "全文");
    issue.put("explanation", "权限边界未说明，无法验收。");
    issue.put("missingConditions", List.of("角色清单"));
    issue.put("questions", List.of("谁可以查看？"));
    issue.put("acceptanceCriteria", List.of("越权访问返回 403"));
    issue.put("relatedRoles", List.of("管理员"));
    issue.put("reworkRisk", "高：后期补权限成本高。");

    Map<String, Object> counts = new LinkedHashMap<>();
    counts.put("high", "high".equals(severity) ? 1 : 0);
    counts.put("medium", "medium".equals(severity) ? 1 : 0);
    counts.put("low", "low".equals(severity) ? 1 : 0);

    Map<String, Object> report = new LinkedHashMap<>();
    report.put("summary", "发现 1 个权限相关风险。");
    report.put("riskLevel", severity);
    report.put("counts", counts);
    report.put("issues", List.of(issue));
    return report;
  }
}
