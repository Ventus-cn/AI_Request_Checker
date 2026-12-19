package com.example.ambiguity.agent;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 结果检查：由程序核对最终回答是否与工具结果一致，不采信模型“已完成”的自述。
 *
 * 覆盖四类历史缺陷：
 * 1. 空回答被当成成功；
 * 2. 只校验“数字出现过”，数字放错位置（高/中/低互换）也能通过；
 * 3. 引用了没有真实检索到的知识库编号；
 * 4. 没有调用统计工具却给出统计结论、或工具失败后仍声称成功。
 */
@Component
public class AnswerChecker {
  public record Result(boolean ok, String reason, String repairMessage) {
  }

  private static final Pattern CITED_KB = Pattern.compile("(?i)KB[-_]?(\\d+)");
  private static final Pattern DELETE_CLAIM = Pattern.compile("已删除|删除成功|已成功删除|已完成删除|删除完成");
  private static final Pattern ISSUE_SUGGESTION =
      Pattern.compile("建议\\s*[：:]|解决(?:方法|方案|建议)|整改(?:方案|建议)|修改建议|修复建议|处理建议");
  private static final String[][] STAT_FIELDS = {
      {"total", "总数", "(?:总数|共计|合计|共有|总共有|一共(?:有)?|档案总数|总共)"},
      {"high", "高风险", "高风险"},
      {"medium", "中风险", "中风险"},
      {"low", "低风险", "低风险"},
  };

  public Result check(AgentRun run, String answer) {
    String text = answer == null ? "" : answer.trim();
    if (text.isEmpty()) {
      return fail("回答为空", "你的回答是空的。请根据工具结果给出中文结论；没有可用结果时明确说明“资料不足，需人工确认”。");
    }

    if (run.statsIntent && run.lastStats == null) {
      return fail("统计类问题没有调用 compute_risk_stats",
          "这是统计类问题，但你没有调用 compute_risk_stats。请先调用该工具，再按工具返回的数字作答。");
    }

    if (run.lastStats != null) {
      List<String> problems = new ArrayList<>();
      for (String[] field : STAT_FIELDS) {
        Object value = run.lastStats.get(field[0]);
        if (!(value instanceof Number number)) continue;
        String expected = String.valueOf(number.intValue());
        if (!labelledNumber(text, field[2], expected)) {
          problems.add(field[1] + "应为 " + expected);
        }
      }
      if (!problems.isEmpty()) {
        return fail("回答与工具统计不一致：" + String.join("、", problems),
            "你的回答与 compute_risk_stats 的结果不一致（" + String.join("、", problems)
                + "）。请按“高风险 N 份、中风险 N 份、低风险 N 份”的对应关系重写，数字不得互换或缺失。");
      }
    }

    if (run.issueListIntent) {
      if (run.issueTotal == null) {
        return fail("用户要求完整问题清单，但还没有读取分页问题明细",
            "用户要求完整问题清单。请调用 get_review_detail（用 number 或 id 指定档案）读取第 1 页问题，"
                + "并继续按 nextPage 取完所有页后再回答。");
      }
      if (run.issueIds.size() < run.issueTotal) {
        String next = run.issueNextPage == null ? "（从 page=1 开始重新逐页读取）"
            : "（page=" + run.issueNextPage + "）";
        return fail("完整问题清单尚未读全：已读 " + run.issueIds.size() + " / " + run.issueTotal + " 条",
            "目前只读取了 " + run.issueIds.size() + " / " + run.issueTotal
                + " 条问题。请继续调用 get_review_detail 读取剩余页" + next + "，直到 hasMore=false。");
      }
      List<String> missingIds = run.issueIds.stream().filter(id -> !text.contains(id)).toList();
      if (!missingIds.isEmpty()) {
        return fail("回答没有逐条列出全部问题，缺少：" + String.join("、", missingIds),
            "回答漏掉了以下问题编号：" + String.join("、", missingIds)
                + "。请逐条列出全部 issue.id 及问题要点，不得用“其余类似”省略。每条可以简短，但必须覆盖全部 "
                + run.issueTotal + " 条。");
      }
      if (run.issueAdviceIntent) {
        List<String> noAdvice = run.issueIds.stream()
            .filter(id -> !hasSuggestion(text, id, run.issueIds))
            .toList();
        if (!noAdvice.isEmpty()) {
          return fail("以下问题没有给出解决方法建议：" + String.join("、", noAdvice),
              "以下问题缺少对应的解决方法建议：" + String.join("、", noAdvice)
                  + "。请为每一条都用“建议：”写一条具体可执行的建议（补规则、阈值、角色权限、异常处理或验收口径）。");
        }
      }
    }

    Set<String> cited = new LinkedHashSet<>();
    Matcher matcher = CITED_KB.matcher(text);
    while (matcher.find()) cited.add("KB-" + matcher.group(1));

    List<String> unretrieved = cited.stream().filter(id -> !run.knowledgeIds.contains(id)).toList();
    if (!unretrieved.isEmpty()) {
      return fail("回答引用了未检索到的知识库编号：" + String.join("、", unretrieved),
          "你引用了本次没有检索到的编号（" + String.join("、", unretrieved)
              + "）。请先调用 search_knowledge，只引用它实际返回的编号，或删除这些编号。");
    }
    if (run.lastKnowledgeCount > 0 && cited.isEmpty()) {
      return fail("使用了知识库结果但没有标注来源编号",
          "你使用了知识库检索结果但没有标注来源编号，请用 [KB-xxx] 标注引用。");
    }

    if (!run.deleteExecuted && DELETE_CLAIM.matcher(text).find()) {
      return fail("声称已删除，但本次没有执行删除",
          "本次没有成功执行 delete_review，不要声称“已删除”。请说明实际状态，或先调用工具并在用户确认后执行。");
    }

    return new Result(true, "ok", "");
  }

  /** 数字必须紧跟在对应标签后面，避免“高风险 0、中风险 1”这类位置互换被判为通过。 */
  private static boolean labelledNumber(String text, String labelPattern, String number) {
    Pattern pattern = Pattern.compile(labelPattern + "[^0-9]{0,8}" + Pattern.quote(number) + "(?![0-9])");
    return pattern.matcher(text).find();
  }

  private static Result fail(String reason, String repairMessage) {
    return new Result(false, reason, repairMessage);
  }

  /** 找到该 issue.id 的某一次出现，其后到下一个 issue.id 之前的文字包含明确的“建议/解决方案”。 */
  private static boolean hasSuggestion(String text, String id, Set<String> allIds) {
    int from = text.indexOf(id);
    while (from >= 0) {
      int end = text.length();
      for (String other : allIds) {
        if (other.equals(id)) continue;
        int position = text.indexOf(other, from + id.length());
        if (position >= 0 && position < end) end = position;
      }
      if (ISSUE_SUGGESTION.matcher(text.substring(from, end)).find()) return true;
      from = text.indexOf(id, from + id.length());
    }
    return false;
  }
}
