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
  void rejectsMissingCounts() {
    Map<String, Object> report = report("AC-1", "high", "管理员只能查看本部门数据");
    report.remove("counts");
    assertThrows(ReportValidator.InvalidReportException.class, () -> ReportValidator.validate(report, INPUT));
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
