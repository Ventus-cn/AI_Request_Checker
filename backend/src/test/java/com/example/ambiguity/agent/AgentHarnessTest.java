package com.example.ambiguity.agent;

import com.example.ambiguity.agent.dto.AgentDtos.RunResponse;
import com.example.ambiguity.agent.tool.Tool;
import com.example.ambiguity.agent.tool.ToolSpec;
import com.example.ambiguity.model.Review;
import com.example.ambiguity.repository.ReviewRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Agent/Harness 的自动化测试（模型使用桩，不消耗真实额度）：
 * 正常完成、参数错误、未知工具、工具异常、工具超时、步数上限、总时限、
 * 人工确认同意/拒绝、结果校验失败。
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:agent_harness_test;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "app.agent.log-dir=target/test-logs",
    "app.qwen-api-key="
})
class AgentHarnessTest {
  @TestConfiguration
  static class StubConfig {
    @Bean
    @Primary
    StubAgentModelClient stubAgentModelClient() {
      return new StubAgentModelClient();
    }

    @Bean
    Tool slowTool() {
      return new Tool() {
        @Override
        public ToolSpec spec() {
          return new ToolSpec("slow_tool", "测试用慢工具", Map.of("type", "object",
              "properties", Map.of(), "required", List.of(), "additionalProperties", false));
        }

        @Override
        public Map<String, Object> execute(Map<String, Object> args) {
          try {
            Thread.sleep(2000);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          return Map.of("ok", true);
        }
      };
    }
  }

  @Autowired
  AgentHarness harness;
  @Autowired
  StubAgentModelClient model;
  @Autowired
  ReviewRepository repository;

  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    model.reset();
    repository.deleteAll();
    // 部分用例会临时调小预算，这里恢复默认值，避免单例字段影响后续用例。
    ReflectionTestUtils.setField(harness, "maxSteps", 6);
    ReflectionTestUtils.setField(harness, "totalTimeoutMs", 60000L);
    ReflectionTestUtils.setField(harness, "toolTimeoutMs", 5000L);
    ReflectionTestUtils.setField(harness, "maxAnswerRetries", 2);
  }

  @Test
  void completesWhenAnswerNumbersMatchToolResult() {
    seed("high");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "compute_risk_stats", "{\"mode\":\"all\"}"));
    model.then(messages -> {
      Map<String, Object> stats = parse(StubAgentModelClient.lastToolResult(messages, "compute_risk_stats"));
      return StubAgentModelClient.text("当前共有 " + stats.get("total") + " 份档案，高风险 " + stats.get("high")
          + " 份、中风险 " + stats.get("medium") + " 份、低风险 " + stats.get("low") + " 份。");
    });

    RunResponse response = harness.start("现在有多少份档案，风险分布如何？");

    assertEquals("SUCCESS", response.status());
    assertEquals(1, response.steps().size());
    assertEquals("compute_risk_stats", response.steps().get(0).tool());
    assertEquals("ok", response.steps().get(0).status());
    assertTrue(response.answer().contains("1 份档案"));
    assertEquals(22, response.promptTokens());
    assertEquals(13, response.completionTokens());
    assertEquals(35, response.totalTokens());
    assertEquals(2, response.modelCalls());
  }

  @Test
  void rejectsInvalidArgumentAndFeedsErrorBackToModel() {
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "list_reviews", "{\"limit\":999}"));
    model.then(messages -> StubAgentModelClient.text("参数不合法，无法完成查询。"));

    RunResponse response = harness.start("列出最近的档案");

    assertEquals("SUCCESS", response.status());
    assertEquals("error", response.steps().get(0).status());
    assertTrue(response.steps().get(0).resultPreview().contains("ARG_INVALID"));
  }

  @Test
  void rejectsUnknownToolName() {
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "delete_all", "{}"));
    model.then(messages -> StubAgentModelClient.text("该操作不在允许范围内。"));

    RunResponse response = harness.start("删除所有档案");

    assertEquals("error", response.steps().get(0).status());
    assertTrue(response.steps().get(0).resultPreview().contains("未知工具"));
  }

  @Test
  void reportsNotFoundForMissingReview() {
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "get_review_detail",
        "{\"id\":\"" + UUID.randomUUID() + "\"}"));
    model.then(messages -> StubAgentModelClient.text("查不到这条档案。"));

    RunResponse response = harness.start("看一下那条档案");

    assertEquals("error", response.steps().get(0).status());
    assertTrue(response.steps().get(0).resultPreview().contains("NOT_FOUND"));
  }

  @Test
  void reportsToolTimeoutAndKeepsRunning() {
    ReflectionTestUtils.setField(harness, "toolTimeoutMs", 50L);
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "slow_tool", "{}"));
    model.then(messages -> StubAgentModelClient.text("工具超时，已停止等待。"));

    RunResponse response = harness.start("测试工具超时");

    assertEquals("error", response.steps().get(0).status());
    assertTrue(response.steps().get(0).resultPreview().contains("TIMEOUT"));
  }

  @Test
  void stopsWhenMaxStepsReached() {
    ReflectionTestUtils.setField(harness, "maxSteps", 1);
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "list_reviews", "{\"limit\":1}"));

    RunResponse response = harness.start("完成一个需要很多步的任务");

    assertEquals("STEP_LIMIT", response.status());
    assertTrue(response.answer().contains("最大执行步数"));
  }

  @Test
  void stopsWhenTotalDeadlineExceeded() {
    // 负预算等价于“期限已过”，用于稳定复现总时限终止路径。
    ReflectionTestUtils.setField(harness, "totalTimeoutMs", -1L);

    RunResponse response = harness.start("任意问题");

    assertEquals("TIMEOUT", response.status());
    assertTrue(response.answer().contains("总时限"));
  }

  @Test
  void asksForConfirmationBeforeDeletingAndDeletesWhenApproved() {
    Review review = seed("medium");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "delete_review",
        "{\"id\":\"" + review.getId() + "\"}"));
    model.then(messages -> StubAgentModelClient.text("已删除该档案。"));

    RunResponse pending = harness.start("删掉那条测试档案");

    assertEquals("NEED_CONFIRM", pending.status());
    assertNotNull(pending.confirm());
    assertEquals("delete_review", pending.confirm().tool());
    assertTrue(repository.existsById(review.getId()));

    RunResponse done = harness.confirm(pending.taskId(), true);

    assertEquals("SUCCESS", done.status());
    assertFalse(repository.existsById(review.getId()));
  }

  @Test
  void doesNotDeleteWhenUserRejects() {
    Review review = seed("medium");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "delete_review",
        "{\"id\":\"" + review.getId() + "\"}"));

    RunResponse pending = harness.start("删掉那条测试档案");
    assertEquals("NEED_CONFIRM", pending.status());

    RunResponse denied = harness.confirm(pending.taskId(), false);

    assertEquals("DENIED", denied.status());
    assertTrue(denied.answer().contains("未删除"));
    assertTrue(repository.existsById(review.getId()));
  }

  @Test
  void failsCheckWhenAnswerContradictsToolNumbers() {
    seed("high");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "compute_risk_stats", "{}"));
    model.then(messages -> StubAgentModelClient.text("共有 0 份档案。"));

    RunResponse response = harness.start("现在有多少份档案？");

    assertEquals("CHECK_FAILED", response.status());
    assertTrue(response.answer().contains("程序校验未通过"));
  }

  @Test
  void repairsAnswerThatCitesKnowledgeWithoutRetrieval() {
    seed("high");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "compute_risk_stats", "{}"));
    model.then(messages -> StubAgentModelClient.text("共有 1 份档案，高风险 1 份、中风险 0 份、低风险 0 份，详见 [KB-003]。"));
    model.then(messages -> StubAgentModelClient.text("共有 1 份档案，高风险 1 份、中风险 0 份、低风险 0 份。"));

    RunResponse response = harness.start("现在有多少份档案？");

    assertEquals("SUCCESS", response.status());
    assertFalse(response.answer().contains("KB-"));
  }

  /** FIX-01：空回答不再是成功。 */
  @Test
  void rejectsEmptyAnswer() {
    seed("high");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "compute_risk_stats", "{}"));
    model.then(messages -> StubAgentModelClient.text("   "));
    model.then(messages -> StubAgentModelClient.text("   "));
    model.then(messages -> StubAgentModelClient.text("   "));

    RunResponse response = harness.start("现在有多少份档案？");

    assertEquals("CHECK_FAILED", response.status());
    assertTrue(response.answer().contains("回答为空"));
  }

  /** FIX-01：数字放错位置（高/中互换）不能再通过。 */
  @Test
  void rejectsSwappedCountsWhenOnlyOrderDiffers() {
    seed("high");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "compute_risk_stats", "{}"));
    // 总数与低风险数字正确，但把“高风险”写成 0，属于位置互换。
    model.then(messages -> StubAgentModelClient.text("当前共有 1 份档案，高风险 0 份、中风险 0 份、低风险 1 份。"));
    model.then(messages -> StubAgentModelClient.text("当前共有 1 份档案，高风险 0 份、中风险 0 份、低风险 1 份。"));
    model.then(messages -> StubAgentModelClient.text("当前共有 1 份档案，高风险 0 份、中风险 0 份、低风险 1 份。"));

    RunResponse response = harness.start("现在有多少份档案？");

    assertEquals("CHECK_FAILED", response.status());
    assertTrue(response.answer().contains("高风险应为 1"));
  }

  /** FIX-01：统计类问题没有工具证据不得通过。 */
  @Test
  void rejectsStatsAnswerWithoutToolEvidence() {
    seed("high");
    model.then(messages -> StubAgentModelClient.text("当前共有 1 份档案，高风险 1 份、中风险 0 份、低风险 0 份。"));
    model.then(messages -> StubAgentModelClient.text("当前共有 1 份档案，高风险 1 份、中风险 0 份、低风险 0 份。"));
    model.then(messages -> StubAgentModelClient.text("当前共有 1 份档案，高风险 1 份、中风险 0 份、低风险 0 份。"));

    RunResponse response = harness.start("现在有多少份档案？");

    assertEquals("CHECK_FAILED", response.status());
    assertTrue(response.answer().contains("compute_risk_stats"));
  }

  /** FIX-01：引用了检索结果之外的知识库编号必须拒绝。 */
  @Test
  void rejectsKnowledgeIdOutsideToolResult() {
    seed("high");
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "search_knowledge", "{\"q\":\"不存在的主题xyz\"}"));
    model.then(messages -> StubAgentModelClient.text("文件上传限制见 [KB-999]。"));
    model.then(messages -> StubAgentModelClient.text("文件上传限制见 [KB-999]。"));
    model.then(messages -> StubAgentModelClient.text("知识库没有返回可用片段，资料不足，需人工确认。"));

    RunResponse response = harness.start("知识库里文件上传有什么限制？");

    assertEquals("SUCCESS", response.status());
    assertFalse(response.answer().contains("KB-999"));
  }

  /** FIX-01：没有执行删除却声称已删除必须拒绝。 */
  @Test
  void rejectsDeleteClaimWithoutExecution() {
    seed("medium");
    model.then(messages -> StubAgentModelClient.text("已删除该档案。"));
    model.then(messages -> StubAgentModelClient.text("本次没有执行删除，档案仍保留。"));

    RunResponse response = harness.start("帮我看一下最近的档案");

    assertEquals("SUCCESS", response.status());
    assertTrue(response.answer().contains("仍保留"));
  }

  @Test
  void readsAllIssuePagesBeforeAnsweringCompleteList() {
    seedWithIssues(3);
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "get_review_detail",
        "{\"number\":1,\"pageSize\":2}"));
    model.then(messages -> StubAgentModelClient.text(
        "ISSUE-001 缺少阈值。\n建议：补充 5 分钟阈值。\nISSUE-002 权限不清。\n建议：明确只读角色与可编辑角色。"));
    model.then(messages -> {
      assertTrue(messages.stream().anyMatch(row -> "system".equals(row.get("role"))
          && String.valueOf(row.get("content")).contains("只读取了 2 / 3")));
      return StubAgentModelClient.toolCall("call_2", "get_review_detail",
          "{\"number\":1,\"page\":2,\"pageSize\":2}");
    });
    model.then(messages -> StubAgentModelClient.text(
        "共 3 个问题。\nISSUE-001 缺少阈值。\n建议：补充 5 分钟阈值。\n"
            + "ISSUE-002 权限不清。\n建议：明确只读角色与可编辑角色。\n"
            + "ISSUE-003 异常缺失。\n建议：补充失败提示与重试规则。"));

    RunResponse response = harness.start("列出第 1 份档案的所有问题，并给每个问题解决建议");

    assertEquals("SUCCESS", response.status());
    assertEquals(2, response.steps().size());
    assertTrue(response.answer().contains("ISSUE-001"));
    assertTrue(response.answer().contains("ISSUE-003"));
  }

  @Test
  void keepsFullIssuePageInModelContextBeyondOldTruncationLimit() {
    seedWithIssues(13);
    model.then(messages -> StubAgentModelClient.toolCall("call_1", "get_review_detail",
        "{\"number\":1}"));
    model.then(messages -> {
      String raw = StubAgentModelClient.lastToolResult(messages, "get_review_detail");
      Map<String, Object> page = parse(raw);
      assertEquals(13, page.get("issueCount"));
      assertEquals(13, ((List<?>) page.get("issues")).size());
      assertEquals("ISSUE-013",
          ((Map<?, ?>) ((List<?>) page.get("issues")).get(12)).get("id"));
      assertTrue(raw.length() > 2000);
      assertTrue(raw.contains("missingConditions"));
      assertTrue(raw.contains("acceptanceCriteria"));

      StringBuilder answer = new StringBuilder("共 13 个问题。\n");
      for (Object value : (List<?>) page.get("issues")) {
        Map<?, ?> issue = (Map<?, ?>) value;
        answer.append(issue.get("id")).append(" ")
            .append(issue.get("explanation")).append("\n")
            .append("建议：补充明确规则、阈值和验收口径。\n");
      }
      return StubAgentModelClient.text(answer.toString());
    });

    RunResponse response = harness.start("请列出第 1 份档案的全部问题，然后给每个问题解决方案");

    assertEquals("SUCCESS", response.status());
    assertEquals(1, response.steps().size());
    assertTrue(response.answer().contains("ISSUE-013"));
  }

  private Review seed(String riskLevel) {
    String report = "{\"summary\":\"测试档案\",\"riskLevel\":\"" + riskLevel
        + "\",\"counts\":{\"high\":1,\"medium\":0,\"low\":0},"
        + "\"issues\":[{\"id\":\"PER-001\",\"type\":\"permission\",\"severity\":\"high\"}]}";
    return repository.save(new Review("用户登录后提交预约，管理员只能查看本部门数据。", "全面审查", report));
  }

  private Review seedWithIssues(int count) {
    List<Map<String, Object>> issues = new ArrayList<>();
    for (int i = 1; i <= count; i++) {
      Map<String, Object> issue = new LinkedHashMap<>();
      issue.put("id", "ISSUE-" + String.format("%03d", i));
      issue.put("type", "ambiguous_term");
      issue.put("severity", "high");
      issue.put("quote", "系统应当自动判断紧急程度，并合理分配给合适的维修人员。");
      issue.put("location", "核心需求");
      issue.put("explanation", "“自动判断紧急程度”和“合理分配”缺少明确的判断规则、分配算法和可验证的输出标准，无法测试和验收。");
      issue.put("missingConditions", List.of("紧急程度的判断依据", "分配规则", "分配结果的预期形式与时间上限"));
      issue.put("questions", List.of("紧急程度的分级标准是什么？", "分配时考虑哪些因素？", "是否要求在特定时间内完成？"));
      issue.put("acceptanceCriteria", List.of("系统能根据预设规则输出紧急程度等级。", "系统分配维修人员后输出人员和分配时间。"));
      issue.put("relatedRoles", List.of("产品经理", "开发", "测试", "后勤人员"));
      issue.put("reworkRisk", "高：规则不明确可能导致开发返工和测试无法验证。");
      issues.add(issue);
    }
    Map<String, Object> report = new LinkedHashMap<>();
    report.put("summary", "测试档案：存在需要明确的规则、阈值和验收口径。");
    report.put("riskLevel", "high");
    report.put("counts", Map.of("high", count, "medium", 0, "low", 0));
    report.put("issues", issues);
    try {
      return repository.save(new Review("校园报修平台需求原文", "全面审查", mapper.writeValueAsString(report)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private Map<String, Object> parse(String json) {
    try {
      return mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
    } catch (Exception e) {
      return Map.of();
    }
  }
}
