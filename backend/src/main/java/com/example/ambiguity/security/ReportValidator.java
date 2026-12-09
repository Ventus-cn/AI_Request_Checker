package com.example.ambiguity.security;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 模型输出的严格校验：字段、枚举、风险计数与原文引用。
 * 校验失败直接抛异常，调用方不得保存或展示该结果。
 */
public final class ReportValidator {
  public static class InvalidReportException extends RuntimeException {
    public InvalidReportException(String message) {
      super("AI 输出未通过字段校验：" + message);
    }
  }

  private static final Set<String> TYPES = Set.of(
      "ambiguous_term", "missing_boundary", "conflict", "permission",
      "testability", "security", "operational", "out_of_scope");
  private static final Set<String> LEVELS = Set.of("high", "medium", "low");
  private static final List<String> ARRAYS = List.of(
      "missingConditions", "questions", "acceptanceCriteria", "relatedRoles");
  private static final int MAX_ISSUES = 50;
  private static final Pattern SPACE = Pattern.compile("\\s+");
  private static final Pattern TRAILING_DOTS = Pattern.compile("[.…]+$");

  private ReportValidator() {}

  public static void validate(Map<String, Object> report, String input) {
    if (report == null) fail("报告为空");
    requireText(report, "summary", "报告");
    String riskLevel = text(report.get("riskLevel"));
    if (!LEVELS.contains(riskLevel)) {
      fail("riskLevel 必须是 high/medium/low，收到：" + riskLevel);
    }
    Object issuesValue = report.get("issues");
    if (!(issuesValue instanceof List<?> issues)) {
      throw new InvalidReportException("缺少 issues 数组");
    }
    if (issues.size() > MAX_ISSUES) {
      fail("issues 数量超过 " + MAX_ISSUES);
    }

    int high = 0;
    int medium = 0;
    int low = 0;
    int index = 0;
    for (Object raw : issues) {
      if (!(raw instanceof Map<?, ?> source)) {
        throw new InvalidReportException("issues[" + index + "] 不是对象");
      }
      Map<String, Object> issue = new LinkedHashMap<>();
      source.forEach((key, value) -> issue.put(String.valueOf(key), value));
      String prefix = "issues[" + index + "]";
      requireText(issue, "id", prefix);
      requireText(issue, "type", prefix);
      requireText(issue, "severity", prefix);
      requireText(issue, "quote", prefix);
      requireText(issue, "location", prefix);
      requireText(issue, "explanation", prefix);
      requireText(issue, "reworkRisk", prefix);

      String type = text(issue.get("type"));
      if (!TYPES.contains(type)) {
        fail(prefix + ".type 不在允许取值内：" + type);
      }
      String severity = text(issue.get("severity"));
      if (!LEVELS.contains(severity)) {
        fail(prefix + ".severity 必须是 high/medium/low，收到：" + severity);
      }
      if ("high".equals(severity)) high++;
      else if ("medium".equals(severity)) medium++;
      else low++;

      for (String field : ARRAYS) {
        Object value = issue.get(field);
        if (value != null && !(value instanceof List<?>)) {
          fail(prefix + "." + field + " 必须是数组");
        }
      }

      String quote = text(issue.get("quote"));
      if (input != null && !input.isBlank()) {
        String compactQuote = TRAILING_DOTS.matcher(compact(quote)).replaceAll("");
        if (compactQuote.length() >= 2 && !compact(input).contains(compactQuote)) {
          fail(prefix + ".quote 无法在原文中逐字核验：" + preview(quote));
        }
      }
      index++;
    }

    Object countsValue = report.get("counts");
    if (!(countsValue instanceof Map<?, ?> counts)) {
      throw new InvalidReportException("缺少 counts 对象");
    }
    int actualHigh = countOf(counts, "high");
    int actualMedium = countOf(counts, "medium");
    int actualLow = countOf(counts, "low");
    if (actualHigh != high || actualMedium != medium || actualLow != low) {
      fail("counts 与问题明细不一致：声明 " + actualHigh + "/" + actualMedium + "/" + actualLow
          + "，实际 " + high + "/" + medium + "/" + low);
    }
  }

  /** 供报告元数据使用：统计问题等级数量。 */
  public static Map<String, Object> counts(Map<String, Object> report) {
    Map<String, Object> result = new LinkedHashMap<>();
    int high = 0, medium = 0, low = 0;
    if (report != null && report.get("issues") instanceof List<?> issues) {
      for (Object raw : issues) {
        if (raw instanceof Map<?, ?> issue) {
          String severity = text(issue.get("severity"));
          if ("high".equals(severity)) high++;
          else if ("medium".equals(severity)) medium++;
          else low++;
        }
      }
    }
    result.put("high", high);
    result.put("medium", medium);
    result.put("low", low);
    return result;
  }

  private static int countOf(Map<?, ?> counts, String key) {
    Object value = counts.get(key);
    if (!(value instanceof Number number)) {
      throw new InvalidReportException("counts." + key + " 必须是数字");
    }
    return number.intValue();
  }

  private static void requireText(Map<String, Object> map, String field, String prefix) {
    Object value = map.get(field);
    if (value == null || String.valueOf(value).isBlank()) {
      fail(prefix + " 缺少必填字段 " + field);
    }
  }

  private static String text(Object value) {
    return value == null ? "" : String.valueOf(value).trim();
  }

  private static String compact(String value) {
    return SPACE.matcher(value == null ? "" : value).replaceAll("");
  }

  private static String preview(String value) {
    String flat = value == null ? "" : value.replaceAll("\\s+", " ").trim();
    return flat.length() <= 40 ? flat : flat.substring(0, 40) + "…";
  }

  private static void fail(String message) {
    throw new InvalidReportException(message);
  }
}
