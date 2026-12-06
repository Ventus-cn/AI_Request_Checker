package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Checks;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Criterion;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.TestSample;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** 程序侧结果检查：结构、原文引用、GWT 与覆盖。不依赖模型自称“已完成”。 */
@Component
public class AcceptanceChecker {
  private static final Set<String> KINDS = Set.of("normal", "insufficient", "out_of_scope");
  private static final Set<String> TEST_KINDS = Set.of("normal", "boundary", "exception");
  private static final Set<String> PRIORITIES = Set.of("must", "should", "could");
  private static final Pattern SPACE = Pattern.compile("\\s+");
  private static final Pattern NUM_UNIT = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(秒|分钟|小时|天|年|MB|GB|KB|字|次|条|个|行|%|元|万元)");
  private static final Pattern ROLE_READONLY = Pattern.compile("只读[^。；\\n]{0,30}(不能|不可|禁止)[^。；\\n]{0,20}修改");
  private static final Pattern ROLE_ALL = Pattern.compile("所有[^。；\\n]{0,20}成员[^。；\\n]{0,20}(都)?可以[^。；\\n]{0,20}修改");
  private static final Pattern ANY_SIZE = Pattern.compile("任意[^。；\\n]{0,10}(大小|尺寸)[^。；\\n]{0,10}(文件|文档)");
  private static final Pattern SIZE_LIMIT = Pattern.compile("不超过\\s*\\d+\\s*(MB|GB|KB)");
  private static final Pattern ZERO_IMPOSSIBLE = Pattern.compile("(?<!\\d)0\\s*(秒|字节)");

  public Checks check(String input, Report report) {
    List<String> messages = new ArrayList<>();
    String kind = report.requirementKind();
    boolean schema = true;

    if (kind == null || !KINDS.contains(kind)) {
      schema = false;
      messages.add("requirementKind 必须是 normal/insufficient/out_of_scope");
      kind = "normal";
    }
    if (blank(report.summary())) {
      schema = false;
      messages.add("缺少 summary");
    }
    if (report.acceptanceCriteria() == null || report.testSamples() == null || report.openQuestions() == null) {
      return new Checks(false, false, false, false, List.of("输出缺少必要数组字段"));
    }

    Set<String> ids = new HashSet<>();
    for (Criterion ac : report.acceptanceCriteria()) {
      if (blank(ac.id()) || blank(ac.title()) || blank(ac.given()) || blank(ac.when())
          || blank(ac.then()) || blank(ac.sourceQuote())) {
        schema = false;
        messages.add("验收标准缺少 id/title/given/when/then/sourceQuote");
      }
      if (!PRIORITIES.contains(ac.priority())) {
        schema = false;
        messages.add("priority 必须是 must/should/could");
      }
      if (!ids.add(String.valueOf(ac.id()))) {
        schema = false;
        messages.add("验收标准编号重复：" + ac.id());
      }
    }
    for (TestSample ts : report.testSamples()) {
      if (blank(ts.id()) || blank(ts.kind()) || blank(ts.input())
          || blank(ts.expected()) || blank(ts.sourceQuote())) {
        schema = false;
        messages.add("测试样例缺少 id/kind/input/expected/sourceQuote");
      }
      if (!TEST_KINDS.contains(ts.kind())) {
        schema = false;
        messages.add("测试样例 kind 必须是 normal/boundary/exception");
      }
    }

    boolean structure;
    boolean coverage;
    boolean grounding;
    if ("normal".equals(kind)) {
      structure = !report.acceptanceCriteria().isEmpty() && report.acceptanceCriteria().stream()
          .allMatch(ac -> !blank(ac.given()) && !blank(ac.when()) && !blank(ac.then()));
      if (!structure) messages.add("验收标准必须同时具备 Given/When/Then");

      if (report.acceptanceCriteria().size() < 1 || report.acceptanceCriteria().size() > 6) {
        coverage = false;
        messages.add("正常需求的验收标准数量应在 1-6 条");
      } else {
        Set<String> kinds = new HashSet<>();
        report.testSamples().forEach(ts -> kinds.add(ts.kind()));
        coverage = kinds.containsAll(TEST_KINDS);
        if (!coverage) messages.add("测试样例未同时覆盖 normal/boundary/exception");
      }

      boolean duplicate = duplicateCriteria(report);
      if (!duplicate) messages.add("验收标准之间存在重复或高度重叠");
      boolean conflict = conflictHandled(input, report);
      if (!conflict) messages.add("原文存在显式冲突，但 openQuestions 未明确指出");
      structure = structure && duplicate && conflict;

      List<String> missing = missingKeyConstraints(input, report);
      if (!missing.isEmpty()) messages.add("关键约束未覆盖：" + String.join("、", missing));
      boolean specific = specificSamples(report);
      if (!specific) messages.add("测试样例的 input 或 expected 过短，无法直接执行");
      coverage = coverage && missing.isEmpty() && specific;

      List<String> quotes = new ArrayList<>();
      report.acceptanceCriteria().forEach(ac -> quotes.add(ac.sourceQuote()));
      report.testSamples().forEach(ts -> quotes.add(ts.sourceQuote()));
      grounding = !quotes.isEmpty();
      String compactInput = compact(input);
      for (String quote : quotes) {
        if (blank(quote) || compact(quote).length() < 6 || !compactInput.contains(compact(quote))) {
          grounding = false;
          messages.add("引用无法在原文中逐字核验：" + preview(quote));
        }
      }
    } else if ("insufficient".equals(kind)) {
      structure = true;
      grounding = true;
      coverage = report.acceptanceCriteria().isEmpty() && report.openQuestions().size() >= 3;
      if (!report.acceptanceCriteria().isEmpty()) messages.add("信息不足时不应生成验收标准");
      if (report.openQuestions().size() < 3) messages.add("信息不足时至少提出 3 个待确认问题");
    } else {
      structure = true;
      grounding = true;
      coverage = report.acceptanceCriteria().isEmpty();
      if (!report.acceptanceCriteria().isEmpty()) messages.add("超出范围时不应生成验收标准");
    }

    return new Checks(schema, grounding, structure, coverage, List.copyOf(messages));
  }

  private boolean duplicateCriteria(Report report) {
    List<String> keys = new ArrayList<>();
    for (Criterion ac : report.acceptanceCriteria()) {
      keys.add(compact(ac.title() + ac.given() + ac.when() + ac.then()));
    }
    for (int i = 0; i < keys.size(); i++) {
      for (int j = i + 1; j < keys.size(); j++) {
        if (keys.get(i).isBlank() || keys.get(j).isBlank()) continue;
        if (keys.get(i).equals(keys.get(j))) return false;
        Set<Character> a = new HashSet<>();
        Set<Character> b = new HashSet<>();
        keys.get(i).chars().forEach(c -> a.add((char) c));
        keys.get(j).chars().forEach(c -> b.add((char) c));
        Set<Character> inter = new HashSet<>(a);
        inter.retainAll(b);
        Set<Character> union = new HashSet<>(a);
        union.addAll(b);
        if (union.isEmpty() || (double) inter.size() / union.size() > 0.85) return false;
      }
    }
    return true;
  }

  /** 只识别测试集中出现的显式冲突模式，不承诺语义级冲突检测。 */
  private boolean conflictDetected(String input) {
    boolean role = ROLE_READONLY.matcher(input).find() && ROLE_ALL.matcher(input).find();
    boolean size = ANY_SIZE.matcher(input).find() && SIZE_LIMIT.matcher(input).find();
    boolean zero = ZERO_IMPOSSIBLE.matcher(input).find();
    boolean prompt = input.contains("不需要任何提示") && input.contains("提示");
    return role || size || zero || prompt;
  }

  private boolean conflictHandled(String input, Report report) {
    if (!conflictDetected(input)) return true;
    for (String question : report.openQuestions()) {
      String q = compact(question);
      if (q.contains("冲突") || q.contains("矛盾")) return true;
    }
    return false;
  }

  private List<String> missingKeyConstraints(String input, Report report) {
    Set<String> required = numericTokens(input);
    if (required.isEmpty()) return List.of();
    StringBuilder hay = new StringBuilder();
    for (Criterion ac : report.acceptanceCriteria()) {
      hay.append(ac.title()).append(ac.given()).append(ac.when()).append(ac.then());
    }
    for (TestSample ts : report.testSamples()) hay.append(ts.expected());
    String compactHay = compact(hay.toString());
    List<String> missing = new ArrayList<>();
    for (String token : required) {
      if (!compactHay.contains(token)) missing.add(token);
    }
    return missing;
  }

  private Set<String> numericTokens(String input) {
    Set<String> tokens = new HashSet<>();
    var matcher = NUM_UNIT.matcher(input == null ? "" : input);
    while (matcher.find()) tokens.add(matcher.group(1) + matcher.group(2));
    return tokens;
  }

  private boolean specificSamples(Report report) {
    for (TestSample ts : report.testSamples()) {
      if (compact(ts.input()).length() < 8 || compact(ts.expected()).length() < 8) return false;
    }
    return true;
  }

  private boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private String compact(String value) {
    return SPACE.matcher(value == null ? "" : value).replaceAll("");
  }

  private String preview(String value) {
    String flat = (value == null ? "" : value).replaceAll("\\s+", " ").trim();
    return flat.length() <= 40 ? flat : flat.substring(0, 40) + "…";
  }
}