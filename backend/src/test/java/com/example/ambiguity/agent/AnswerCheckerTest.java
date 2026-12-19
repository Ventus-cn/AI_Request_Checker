package com.example.ambiguity.agent;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 回答校验的规则级测试：直接构造运行状态，不依赖模型与数据库。
 * 对应提交前缺陷 FIX-01（空回答、数字位置、未检索编号、无工具统计、虚假删除）。
 */
class AnswerCheckerTest {
  private final AnswerChecker checker = new AnswerChecker();

  private AgentRun run() {
    AgentRun run = new AgentRun("task-test", "现在有多少份档案，风险分布如何？", System.currentTimeMillis() + 60_000);
    run.statsIntent = true;
    return run;
  }

  private Map<String, Object> stats(int total, int high, int medium, int low) {
    Map<String, Object> stats = new LinkedHashMap<>();
    stats.put("total", total);
    stats.put("high", high);
    stats.put("medium", medium);
    stats.put("low", low);
    return stats;
  }

  @Test
  void acceptsCorrectlyLabelledStats() {
    AgentRun run = run();
    run.lastStats = stats(3, 1, 1, 1);

    AnswerChecker.Result result = checker.check(run, "当前共有 3 份档案，高风险 1 份、中风险 1 份、低风险 1 份。");

    assertTrue(result.ok(), result.reason());
  }

  @Test
  void rejectsEmptyAnswer() {
    AgentRun run = run();
    run.lastStats = stats(1, 1, 0, 0);

    AnswerChecker.Result result = checker.check(run, "   ");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("回答为空"));
  }

  @Test
  void rejectsSwappedRiskNumbers() {
    AgentRun run = run();
    run.lastStats = stats(3, 1, 1, 1);

    // 三个数字都出现过，但与标签的对应关系被交换。
    AnswerChecker.Result result = checker.check(run, "当前共有 3 份档案，高风险 3 份、中风险 1 份、低风险 1 份。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("高风险应为 1"));
  }

  @Test
  void rejectsStatsWithoutToolEvidence() {
    AgentRun run = run();

    AnswerChecker.Result result = checker.check(run, "当前共有 3 份档案，高风险 1 份、中风险 1 份、低风险 1 份。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("compute_risk_stats"));
  }

  @Test
  void rejectsKnowledgeIdThatWasNotRetrieved() {
    AgentRun run = run();
    run.statsIntent = false;
    run.lastKnowledgeCount = 1;
    run.knowledgeIds.add("KB-003");

    AnswerChecker.Result result = checker.check(run, "文件上传上限见 [KB-003]，另见 [KB-999]。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("KB-999"));
  }

  @Test
  void acceptsKnowledgeIdFromToolResult() {
    AgentRun run = run();
    run.statsIntent = false;
    run.lastKnowledgeCount = 1;
    run.knowledgeIds.add("KB-003");

    AnswerChecker.Result result = checker.check(run, "文件上传上限见 [KB-003]。");

    assertTrue(result.ok(), result.reason());
  }

  @Test
  void rejectsDeleteClaimWithoutExecution() {
    AgentRun run = run();
    run.statsIntent = false;

    AnswerChecker.Result result = checker.check(run, "已删除该档案。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("没有执行删除"));
  }

  @Test
  void rejectsIssueListWithoutReadingPagedDetail() {
    AgentRun run = new AgentRun("task-issues", "列出所有问题并给建议", System.currentTimeMillis() + 60_000);
    run.issueListIntent = true;

    AnswerChecker.Result result = checker.check(run, "ISSUE-001 问题，建议：补充阈值。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("还没有读取分页问题明细"));
    assertTrue(result.repairMessage().contains("get_review_detail"));
  }

  @Test
  void rejectsIncompleteIssuePagesAndTellsNextPage() {
    AgentRun run = new AgentRun("task-issues", "列出所有问题", System.currentTimeMillis() + 60_000);
    run.issueListIntent = true;
    run.issueTotal = 3;
    run.issueNextPage = 2;
    run.issueIds.add("ISSUE-001");

    AnswerChecker.Result result = checker.check(run, "ISSUE-001 问题，建议：补充阈值。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("1 / 3"));
    assertTrue(result.repairMessage().contains("page=2"));
  }

  @Test
  void rejectsAnswerThatOmitsIssueIds() {
    AgentRun run = new AgentRun("task-issues", "列出所有问题", System.currentTimeMillis() + 60_000);
    run.issueListIntent = true;
    run.issueTotal = 2;
    run.issueIds.add("ISSUE-001");
    run.issueIds.add("ISSUE-002");

    AnswerChecker.Result result = checker.check(run, "ISSUE-001 问题，建议：补充阈值。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("ISSUE-002"));
    assertTrue(result.repairMessage().contains("逐条列出全部"));
  }

  @Test
  void rejectsIssueWithoutCorrespondingSuggestion() {
    AgentRun run = new AgentRun("task-issues", "列出所有问题并给建议", System.currentTimeMillis() + 60_000);
    run.issueListIntent = true;
    run.issueAdviceIntent = true;
    run.issueTotal = 2;
    run.issueIds.add("ISSUE-001");
    run.issueIds.add("ISSUE-002");

    AnswerChecker.Result result = checker.check(run,
        "ISSUE-001 缺少阈值。建议：补充 5 分钟阈值。\nISSUE-002 权限边界不清。需要完善。");

    assertFalse(result.ok());
    assertTrue(result.reason().contains("ISSUE-002"));
    assertTrue(result.repairMessage().contains("建议："));
  }

  @Test
  void acceptsFullIssueListWithSuggestionForEachIssue() {
    AgentRun run = new AgentRun("task-issues", "列出所有问题并给每个问题建议", System.currentTimeMillis() + 60_000);
    run.issueListIntent = true;
    run.issueAdviceIntent = true;
    run.issueTotal = 2;
    run.issueIds.add("ISSUE-001");
    run.issueIds.add("ISSUE-002");

    AnswerChecker.Result result = checker.check(run,
        "共 2 个问题。\nISSUE-001 缺少阈值。\n建议：补充 5 分钟阈值。\n"
            + "ISSUE-002 权限边界不清。\n建议：明确只读角色和可编辑角色的权限。");

    assertTrue(result.ok(), result.reason());
  }
}
