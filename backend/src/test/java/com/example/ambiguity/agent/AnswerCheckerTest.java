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
}
