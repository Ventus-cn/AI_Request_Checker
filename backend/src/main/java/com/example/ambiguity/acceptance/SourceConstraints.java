package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.ConstraintCheck;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Criterion;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.TestSample;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 来源约束清单：由程序从需求原文中提取“数值 + 单位 + 所在句”的约束，
 * 用于两件事：
 * 1. 在修复版 Prompt 中把清单交给模型，要求逐条落到验收标准或测试样例；
 * 2. 在程序检查中按来源句核验覆盖，而不是只在拼起来的大段文字里找数字。
 *
 * 覆盖判定要求同一条验收标准或同一条测试样例 expected 同时满足：
 * - 出现相同的“数字+单位”（允许空格差异，不允许改写数值或单位）；
 * - 出现来源句窗口内的至少一个上下文关键词（unit 本身除外），避免数字出现在无关字段被判为覆盖；
 * - 来源句含上限/下限/否定/限定等条件词时，对应标准也要有等价条件表达。
 *
 * 这是确定性规则检查，不是语义理解；条件与否定表达的同义改写仍需要人工核对。
 */
public final class SourceConstraints {
  private static final Pattern NUM_UNIT = Pattern.compile(
      "(\\d+(?:\\.\\d+)?)\\s*(个字|字|位|名|人|秒|分钟|小时|天|年|MB|GB|KB|次|条|个|行|%|元|万元)");
  /**
   * 行首的章节编号，如“3.3 个人资料”“4.2 管理员审核”“1. 项目概述”。
   * 若不剔除，“3.3 个人资料”会被 NUM_UNIT 里的“3.3 + 个”误识别成数值约束“3.3个”，
   * 变成模型不可能合理覆盖的假约束。只剔除编号本身，保留后面的正文。
   */
  private static final Pattern SECTION_NUMBER = Pattern.compile(
      "(?m)^[\\t ]*(?:\\d+(?:\\.\\d+)+(?:[.、．])?|\\d+[.、．])[\\t ]*");
  private static final Pattern HAN = Pattern.compile("[\\p{IsHan}]+");
  private static final Pattern SPACE = Pattern.compile("\\s+");

  private static final Set<String> STOP_ANCHORS = Set.of(
      "用户", "可以", "需要", "应该", "必须", "不得", "不能", "以及", "或者", "并且",
      "如果", "否则", "进行", "处理", "系统", "支持", "一个", "不是", "而是", "同时",
      "只能", "其中", "所有", "以下", "以上", "关于", "对于", "通过", "要求", "实现",
      "功能", "能够", "不会", "没有", "就是", "还是", "已经", "然后", "时候");
  /** 条件/否定词不参与“上下文关键词”判定，避免“标题不超过 5000 字”也算覆盖“正文不超过 5000 字”。 */
  private static final Set<String> CUE_ANCHORS = Set.of(
      "不超", "超过", "超出", "不得", "不能", "不可", "禁止", "无法", "不少", "少于",
      "至少", "最多", "上限", "下限", "以内", "以上", "只能", "只有", "拒绝", "提示",
      "失败", "错误", "允许", "必须", "需要", "应该");

  private static final Pattern CUE_UPPER_SRC = Pattern.compile("不超过|不得超过|不超|最多|上限|≤|<=|不高于");
  // 条件词允许常见同义表达：例如原文“不超过 10MB”可以写成“超过 10MB 时拒绝上传”，
  // 语义仍是上限约束；判定覆盖的核心是同一条标准里的数字+单位与来源句关键词。
  private static final Pattern CUE_UPPER_OK = Pattern.compile("不超过|不得超过|不超|最多|上限|≤|<=|不高于|以内|内|超过|超出|大于|高于");
  private static final Pattern CUE_LOWER_SRC = Pattern.compile("不少于|不低于|至少|下限|≥|>=|不得少于");
  private static final Pattern CUE_LOWER_OK = Pattern.compile("不少于|不低于|至少|下限|≥|>=|不得少于|以上");
  private static final Pattern CUE_NEG_SRC = Pattern.compile("不能|不得|禁止|不可|不允许|无法");
  private static final Pattern CUE_NEG_OK = Pattern.compile("不能|不得|禁止|不可|不允许|无法|拒绝|失败|错误|提示");
  private static final Pattern CUE_ONLY_SRC = Pattern.compile("只能|只有|仅(?:限|能|可)?");
  private static final Pattern CUE_ONLY_OK = Pattern.compile("只能|只有|仅|唯一");

  private SourceConstraints() {}

  /** 一条来源约束：token 已压缩空白（如 10000行），clause 为原文所在句（过长时裁剪为窗口）。 */
  public record Constraint(String token, String clause, List<String> anchors, String cue) {}

  public static List<Constraint> extract(String input) {
    if (input == null || input.isBlank()) return List.of();
    String scanInput = stripSectionNumbers(input);
    Map<String, Constraint> unique = new LinkedHashMap<>();
    Matcher matcher = NUM_UNIT.matcher(scanInput);
    while (matcher.find()) {
      String number = matcher.group(1);
      String unit = matcher.group(2);
      String token = number + unit;
      if (unique.containsKey(token)) continue;
      String clause = clauseOf(input, matcher.start(), matcher.end());
      List<String> anchors = anchorsOf(input, matcher.start(), matcher.end(), unit);
      String cue = cueOf(clause);
      unique.put(token, new Constraint(token, clause, anchors, cue));
    }
    return List.copyOf(unique.values());
  }

  /** 把行首的章节编号替换为等长空格，便于保持原文下标不变。 */
  static String stripSectionNumbers(String input) {
    Matcher matcher = SECTION_NUMBER.matcher(input);
    StringBuilder builder = new StringBuilder(input);
    while (matcher.find()) {
      for (int i = matcher.start(); i < matcher.end(); i++) builder.setCharAt(i, ' ');
    }
    return builder.toString();
  }

  /** 给模型看的来源约束清单；没有数值约束时返回空串。 */
  public static String promptBlock(String input) {
    List<Constraint> constraints = extract(input);
    if (constraints.isEmpty()) return "";
    StringBuilder builder = new StringBuilder();
    builder.append("\n\n来源约束清单（程序从原文提取，必须逐条覆盖；数字与单位不得改写或遗漏，")
        .append("每条约束必须出现在某条 acceptanceCriteria 的 then 或 testSamples 的 expected 中）：\n");
    for (int i = 0; i < constraints.size(); i++) {
      Constraint constraint = constraints.get(i);
      builder.append(i + 1).append(". [").append(constraint.token()).append("] ")
          .append(constraint.clause()).append('\n');
    }
    builder.append("如果约束超过 5 条，请按流程或模块合并到 1-6 条验收标准中，")
        .append("合并后每个数字与单位仍必须逐条出现，不得因为合并而删除约束。\n");
    return builder.toString();
  }

  /** 逐条检查覆盖情况，结果随检查器返回，界面可显示每条约束被哪条验收/样例覆盖。 */
  public static List<ConstraintCheck> check(String input, Report report) {
    List<Constraint> constraints = extract(input);
    if (constraints.isEmpty()) return List.of();
    List<Criterion> criteria = report.acceptanceCriteria() == null ? List.of() : report.acceptanceCriteria();
    List<TestSample> samples = report.testSamples() == null ? List.of() : report.testSamples();
    List<ConstraintCheck> rows = new ArrayList<>();
    for (Constraint constraint : constraints) {
      String coveredBy = null;
      for (Criterion criterion : criteria) {
        String haystack = compact(criterion.title() + criterion.given() + criterion.when() + criterion.then());
        if (covers(constraint, haystack)) {
          coveredBy = criterion.id();
          break;
        }
      }
      if (coveredBy == null) {
        for (TestSample sample : samples) {
          if (covers(constraint, compact(sample.expected()))) {
            coveredBy = sample.id();
            break;
          }
        }
      }
      rows.add(new ConstraintCheck(constraint.token(), constraint.clause(), coveredBy != null, coveredBy));
    }
    return rows;
  }

  private static boolean covers(Constraint constraint, String haystack) {
    if (haystack == null || haystack.isEmpty()) return false;
    if (!haystack.contains(constraint.token())) return false;
    if (!constraint.anchors().isEmpty()
        && constraint.anchors().stream().noneMatch(haystack::contains)) return false;
    return cueMatches(constraint.cue(), haystack);
  }

  private static boolean cueMatches(String cue, String text) {
    if (cue == null || cue.isBlank()) return true;
    return switch (cue) {
      case "upper" -> CUE_UPPER_OK.matcher(text).find();
      case "lower" -> CUE_LOWER_OK.matcher(text).find();
      case "negative" -> CUE_NEG_OK.matcher(text).find();
      case "only" -> CUE_ONLY_OK.matcher(text).find();
      default -> true;
    };
  }

  private static String cueOf(String clause) {
    if (CUE_UPPER_SRC.matcher(clause).find()) return "upper";
    if (CUE_LOWER_SRC.matcher(clause).find()) return "lower";
    if (CUE_NEG_SRC.matcher(clause).find()) return "negative";
    if (CUE_ONLY_SRC.matcher(clause).find()) return "only";
    return null;
  }

  private static String clauseOf(String input, int start, int end) {
    int clauseStart = start;
    while (clauseStart > 0 && !isBreak(input.charAt(clauseStart - 1))) clauseStart--;
    int clauseEnd = end;
    while (clauseEnd < input.length() && !isBreak(input.charAt(clauseEnd))) clauseEnd++;
    String clause = input.substring(clauseStart, clauseEnd).trim();
    if (clause.length() > 90) {
      int matchInClause = Math.max(0, start - clauseStart);
      int from = Math.max(0, matchInClause - 32);
      int to = Math.min(clause.length(), matchInClause + (end - start) + 32);
      clause = (from > 0 ? "…" : "") + clause.substring(from, to).trim() + (to < clause.length() ? "…" : "");
    }
    return clause;
  }

  private static List<String> anchorsOf(String input, int start, int end, String unit) {
    int from = Math.max(0, start - 14);
    int to = Math.min(input.length(), end + 14);
    String window = input.substring(from, to);
    Set<String> anchors = new LinkedHashSet<>();
    Matcher matcher = HAN.matcher(window);
    while (matcher.find()) {
      String run = matcher.group();
      for (int i = 0; i + 1 < run.length(); i++) {
        String bigram = run.substring(i, i + 2);
        if (STOP_ANCHORS.contains(bigram)) continue;
        if (CUE_ANCHORS.contains(bigram)) continue;
        // 单位本身不算上下文关键词，否则“5 分钟”只要标准里提到“分钟”就会被判为覆盖。
        if (unit.length() >= 2 && (unit.equals(bigram) || unit.contains(bigram))) continue;
        anchors.add(bigram);
        if (anchors.size() >= 16) return List.copyOf(anchors);
      }
    }
    return List.copyOf(anchors);
  }

  private static boolean isBreak(char value) {
    return value == '。' || value == '；' || value == ';' || value == '\n'
        || value == '！' || value == '？' || value == '!' || value == '?';
  }

  private static String compact(String value) {
    return SPACE.matcher(value == null ? "" : value).replaceAll("");
  }
}
