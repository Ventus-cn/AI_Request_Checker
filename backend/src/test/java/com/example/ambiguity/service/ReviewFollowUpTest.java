package com.example.ambiguity.service;

import com.example.ambiguity.model.Review;
import com.example.ambiguity.repository.ReviewRepository;
import com.example.ambiguity.security.ReportValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 追问与版本的回归测试（对应 FIX-02 / FIX-03）：
 * - 追问的 quote 只与档案原文核验，问题文字不能当证据；
 * - 每条版本都有序号与生成时间，旧格式报告显示“历史时间未知”；
 * - 两个并发追问都会保留，不互相覆盖。
 *
 * 模型用本地 HTTP 桩，不消耗真实额度。
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:review_followup_test;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "app.agent.log-dir=target/test-logs"
})
class ReviewFollowUpTest {
  private static final String TEXT = "用户登录后可以提交预约，管理员只能查看本部门数据。";

  @Autowired ReviewService reviews;
  @Autowired AiReviewService ai;
  @Autowired ReviewRepository repository;

  private final ObjectMapper mapper = new ObjectMapper();
  private HttpServer server;
  private final AtomicInteger modelCalls = new AtomicInteger();
  private volatile String reportContent;

  @BeforeEach
  void setUp() throws Exception {
    repository.deleteAll();
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/chat", exchange -> {
      modelCalls.incrementAndGet();
      exchange.getRequestBody().readAllBytes();
      String body = mapper.writeValueAsString(Map.of("choices", List.of(Map.of(
          "finish_reason", "stop",
          "message", Map.of("role", "assistant", "content", reportContent))),
          "usage", Map.of("prompt_tokens", 11, "completion_tokens", 7)));
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
      exchange.sendResponseHeaders(200, bytes.length);
      exchange.getResponseBody().write(bytes);
      exchange.close();
    });
    server.start();
    ReflectionTestUtils.setField(ai, "mode", "qwen");
    ReflectionTestUtils.setField(ai, "apiKey", "test-key");
    ReflectionTestUtils.setField(ai, "model", "deepseek-v4.1-flash");
    ReflectionTestUtils.setField(ai, "thinking", false);
    ReflectionTestUtils.setField(ai, "url", "http://127.0.0.1:" + server.getAddress().getPort() + "/chat");
    reportContent = validReport("用户登录后可以提交预约", "low");
  }

  @AfterEach
  void tearDown() {
    if (server != null) server.stop(0);
  }

  @Test
  void followUpRejectsQuoteTakenFromQuestionText() {
    Review archive = seedArchive(null);
    reportContent = validReport("哪些条件需要进一步明确？", "medium");

    assertThrows(ReportValidator.InvalidReportException.class,
        () -> reviews.follow(archive.getId(), "哪些条件需要进一步明确？"));

    Review unchanged = repository.findById(archive.getId()).orElseThrow();
    assertEquals("[]", unchanged.getVersionsJson(), "校验失败时版本不应增加");
    assertFalse(unchanged.getReportJson().contains("哪些条件需要进一步明确？\""));
  }

  @Test
  void followUpKeepsVersionLabelAndTime() {
    // 新代码保存的报告带 generatedAt；旧格式（没有该字段）由 legacy 用例覆盖。
    Review archive = seedArchive("{\"summary\":\"初始报告\",\"riskLevel\":\"low\","
        + "\"counts\":{\"high\":0,\"medium\":0,\"low\":0},\"issues\":[],"
        + "\"generatedAt\":\"2026-12-15T02:00:00Z\"}");

    var response = reviews.follow(archive.getId(), "还有哪些边界条件？");

    assertEquals(2, response.currentVersion());
    assertEquals(1, response.versions().size());
    Map<String, Object> previous = response.versions().get(0);
    assertEquals("v1", previous.get("versionLabel"));
    assertNotNull(previous.get("generatedAt"), "修复后生成的版本必须有独立时间");
    assertEquals(true, previous.get("timeKnown"));
    assertEquals("v2", response.report().get("versionLabel"));
    assertEquals("还有哪些边界条件？", response.report().get("followUpQuestion"));
    Map<?, ?> modelInfo = (Map<?, ?>) response.report().get("modelInfo");
    assertNotNull(modelInfo, "报告应记录实际生成来源");
    assertEquals("model", modelInfo.get("source"));
    assertEquals("deepseek-v4.1-flash", modelInfo.get("model"));
    assertEquals(true, modelInfo.get("modelCalled"));
    assertNotNull(modelInfo.get("provider"));
    Map<?, ?> tokenUsage = (Map<?, ?>) response.report().get("tokenUsage");
    assertNotNull(tokenUsage, "报告应记录本次生成的 token 消耗");
    assertEquals(11, tokenUsage.get("promptTokens"));
    assertEquals(7, tokenUsage.get("completionTokens"));
    assertEquals(18, tokenUsage.get("totalTokens"));
    assertEquals(1, tokenUsage.get("calls"));
  }

  @Test
  void legacyReportIsReportedAsUnknownTime() {
    Review archive = seedArchive("{\"summary\":\"旧报告\",\"riskLevel\":\"low\","
        + "\"counts\":{\"high\":0,\"medium\":0,\"low\":0},\"issues\":[]}");

    var response = reviews.get(archive.getId());

    assertEquals(1, response.currentVersion());
    assertEquals(true, response.report().containsKey("timeKnown"));
    assertEquals(false, response.report().get("timeKnown"), "旧格式报告没有生成时间，应标记为未知");
    assertNull(response.report().get("generatedAt"));
    assertNull(response.report().get("modelInfo"), "旧报告不伪造模型身份");
  }

  @Test
  void twoConcurrentFollowUpsBothSurvive() throws Exception {
    Review archive = seedArchive(null);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<?>> futures = new ArrayList<>();
    for (String question : List.of("第一个问题：还需要哪些边界？", "第二个问题：权限怎么写？")) {
      futures.add(pool.submit(() -> {
        start.await();
        return reviews.follow(archive.getId(), question);
      }));
    }
    start.countDown();
    for (Future<?> future : futures) future.get(30, TimeUnit.SECONDS);
    pool.shutdown();

    var response = reviews.get(archive.getId());
    assertEquals(3, response.currentVersion(), "两条并发追问都应保留");
    assertEquals(2, response.versions().size());
    assertEquals("v1", response.versions().get(0).get("versionLabel"));
    assertEquals("v2", response.versions().get(1).get("versionLabel"));
  }

  @Test
  void emptyQuestionIsRejectedBeforeModelCall() {
    Review archive = seedArchive(null);
    int before = modelCalls.get();

    assertThrows(IllegalArgumentException.class, () -> reviews.follow(archive.getId(), "   "));

    assertEquals(before, modelCalls.get());
  }

  private Review seedArchive(String reportOverride) {
    String report = reportOverride != null ? reportOverride : validReport("用户登录后可以提交预约", "low")
        .replace("\"summary\":\"补充分析\"", "\"summary\":\"初始报告\"");
    return repository.save(new Review(TEXT, "全面审查", report));
  }

  private String validReport(String quote, String risk) {
    Map<String, Object> issue = new LinkedHashMap<>();
    issue.put("id", "F-001");
    issue.put("type", "testability");
    issue.put("severity", risk);
    issue.put("quote", quote);
    issue.put("location", "第 1 行");
    issue.put("explanation", "缺少可验证的验收口径。");
    issue.put("missingConditions", List.of("边界条件"));
    issue.put("questions", List.of("如何判断完成？"));
    issue.put("acceptanceCriteria", List.of("给定输入时返回明确状态"));
    issue.put("relatedRoles", List.of("测试"));
    issue.put("reworkRisk", "低：补充验收标准即可");
    Map<String, Object> counts = new LinkedHashMap<>();
    counts.put("high", "high".equals(risk) ? 1 : 0);
    counts.put("medium", "medium".equals(risk) ? 1 : 0);
    counts.put("low", "low".equals(risk) ? 1 : 0);
    Map<String, Object> report = new LinkedHashMap<>();
    report.put("summary", "补充分析");
    report.put("riskLevel", risk);
    report.put("counts", counts);
    report.put("issues", List.of(issue));
    try {
      return mapper.writeValueAsString(report);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
