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
  /** 空白和表格分隔符只是版式，不改变引用文字本身。Word 表格被模型按单元格拼接引用时应能核验。 */
  private static final Pattern LAYOUT = Pattern.compile("[\\s|｜]+");
  private static final Pattern TRAILING_DOTS = Pattern.compile("[.…]+$");
  /** 表格列被模型略过、多段原文被模型用分号串起来时允许少量版式差异，但大部分字符必须逐字命中。 */
  private static final int QUOTE_GRAM = 4;
  private static final int QUOTE_FUZZY_MIN = 12;
  private static final double QUOTE_GRAM_COVERAGE = 0.85;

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
    String compactInput = compact(input);
    java.util.Set<String> inputGrams = null;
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
        boolean matched = compactQuote.length() >= 2 && compactInput.contains(compactQuote);
        if (!matched && compactQuote.length() >= QUOTE_FUZZY_MIN) {
          if (inputGrams == null) inputGrams = fourGrams(compactInput);
          matched = gramCoverage(inputGrams, compactQuote) >= QUOTE_GRAM_COVERAGE;
        }
        if (compactQuote.length() >= 2 && !matched) {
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

  /**
   * 用程序重算统计字段，而不是采信模型自报的 counts / riskLevel。
   *
   * 模型经常把 counts 算错（例如声明 4/5/1、实际 4/6/1），这类错误不影响问题明细本身，
   * 但会让界面数字与发现项对不上。这里以 issues 为准重算，并在报告里留痕，
   * 让“统计数字由程序生成”可追溯，同时避免把一次可自动纠正的算术错误变成 502。
   *
   * @return true 表示发生了纠正
   */
  public static boolean normalizeStats(Map<String, Object> report) {
    if (report == null || !(report.get("issues") instanceof List<?>)) return false;
    Map<String, Object> actual = counts(report);
    boolean changed = false;
    Object declared = report.get("counts");
    boolean same = declared instanceof Map<?, ?> map
        && numberEquals(map.get("high"), actual.get("high"))
        && numberEquals(map.get("medium"), actual.get("medium"))
        && numberEquals(map.get("low"), actual.get("low"));
    if (!same) {
      report.put("counts", actual);
      changed = true;
    }
    String level = text(report.get("riskLevel"));
    String expected = ((Number) actual.get("high")).intValue() > 0 ? "high"
        : ((Number) actual.get("medium")).intValue() > 0 ? "medium" : "low";
    // 只向上修正：高风险存在时不能仍报“低风险”；不把模型判断的风险等级往下压。
    if (!LEVELS.contains(level) || rank(expected) > rank(level)) {
      report.put("riskLevel", expected);
      changed = true;
    }
    if (changed) report.put("statsRecalculated", true);
    return changed;
  }

  private static int rank(String level) {
    return switch (level) {
      case "high" -> 3;
      case "medium" -> 2;
      default -> 1;
    };
  }

  private static boolean numberEquals(Object declared, Object actual) {
    if (!(declared instanceof Number left) || !(actual instanceof Number right)) return false;
    return left.intValue() == right.intValue();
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
    return LAYOUT.matcher(value == null ? "" : value).replaceAll("");
  }

  private static java.util.Set<String> fourGrams(String compactInput) {
    java.util.Set<String> grams = new java.util.HashSet<>();
    for (int i = 0; i + QUOTE_GRAM <= compactInput.length(); i++) {
      grams.add(compactInput.substring(i, i + QUOTE_GRAM));
    }
    return grams;
  }

  private static double gramCoverage(java.util.Set<String> inputGrams, String compactQuote) {
    int total = compactQuote.length() - QUOTE_GRAM + 1;
    if (total <= 0) return 0;
    int hit = 0;
    for (int i = 0; i < total; i++) {
      if (inputGrams.contains(compactQuote.substring(i, i + QUOTE_GRAM))) hit++;
    }
    return (double) hit / total;
  }

  private static String preview(String value) {
    String flat = value == null ? "" : value.replaceAll("\\s+", " ").trim();
    return flat.length() <= 40 ? flat : flat.substring(0, 40) + "…";
  }

  private static void fail(String message) {
    throw new InvalidReportException(message);
  }
}
