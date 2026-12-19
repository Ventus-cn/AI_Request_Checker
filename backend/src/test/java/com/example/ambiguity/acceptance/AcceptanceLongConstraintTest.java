package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Checks;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.ConstraintCheck;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.RunRequest;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.RunResponse;
import com.example.ambiguity.acceptance.model.AcceptanceModelClient;
import com.example.ambiguity.security.SecurityAuditLogger;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FIX-09 长约束用例 EV-18：模型输出必须覆盖来源约束清单中的每个数字+单位，
 * 并且清单确实随请求交给模型；遗漏 10000 行时进入修复并在修复提示里点名。
 */
class AcceptanceLongConstraintTest {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private AcceptanceService service(AcceptanceModelClient client, int maxAttempts) {
    AcceptanceProperties props = new AcceptanceProperties();
    props.setMaxAttempts(maxAttempts);
    return new AcceptanceService(client, new AcceptancePrompts(), props,
        mock(AcceptanceRunLogger.class), new AcceptanceChecker(), new ScopeGuard(), mock(SecurityAuditLogger.class));
  }

  @Test
  void goodEv18ReportCoversEverySourceConstraint() throws Exception {
    Report report = MAPPER.readValue(goodEv18Json(), Report.class);
    Checks checks = new AcceptanceChecker().check(SourceConstraintsTest.EV18, report);

    assertTrue(checks.acceptable(), String.join("；", checks.messages()));
    assertEquals(10, checks.constraints().size());
    assertTrue(checks.constraints().stream().allMatch(ConstraintCheck::covered),
        "未覆盖：" + checks.constraints().stream().filter(c -> !c.covered()).map(ConstraintCheck::token).toList());
  }

  @Test
  void checklistIsSentToModel() throws Exception {
    AcceptanceModelClient client = mock(AcceptanceModelClient.class);
    AtomicReference<String> firstUser = new AtomicReference<>();
    when(client.chat(anyList())).thenAnswer(inv -> {
      List<Map<String, String>> messages = inv.getArgument(0);
      if (firstUser.get() == null) {
        firstUser.set(messages.stream().filter(m -> "user".equals(m.get("role")))
            .map(m -> m.get("content")).findFirst().orElse(""));
      }
      return new AcceptanceModelClient.ChatResult(goodEv18Json(), 100, 80, 1200);
    });

    RunResponse response = service(client, 3).run(new RunRequest(SourceConstraintsTest.EV18, "revised", "model"));

    assertEquals("SUCCESS", response.status());
    assertTrue(firstUser.get().contains("来源约束清单"));
    assertTrue(firstUser.get().contains("[10000行]"));
    assertTrue(firstUser.get().contains("[10个字]"));
    assertTrue(firstUser.get().contains("数字与单位不得改写或遗漏"));
  }

  @Test
  void missingExportLimitIsNamedInRepairAndThenFixed() throws Exception {
    AcceptanceModelClient client = mock(AcceptanceModelClient.class);
    AtomicInteger calls = new AtomicInteger();
    List<String> repairMessages = new ArrayList<>();
    when(client.chat(anyList())).thenAnswer(inv -> {
      List<Map<String, String>> messages = inv.getArgument(0);
      int call = calls.incrementAndGet();
      if (call == 1) return new AcceptanceModelClient.ChatResult(missingExportLimitJson(), 100, 80, 1000);
      repairMessages.add(messages.stream().filter(m -> "user".equals(m.get("role")))
          .map(m -> m.get("content")).reduce((a, b) -> b).orElse(""));
      return new AcceptanceModelClient.ChatResult(goodEv18Json(), 100, 90, 1000);
    });

    RunResponse response = service(client, 3).run(new RunRequest(SourceConstraintsTest.EV18, "revised", "model"));

    assertEquals("SUCCESS", response.status());
    assertEquals(2, response.attempts());
    assertTrue(repairMessages.get(0).contains("关键约束未覆盖"));
    assertTrue(repairMessages.get(0).contains("10000行"));
  }

  @Test
  void boundaryAccepts100000CharsAndRejects100001() {
    AcceptanceModelClient client = mock(AcceptanceModelClient.class);
    AcceptanceService service = service(client, 3);

    RunResponse accepted = service.run(new RunRequest("需".repeat(100000), "revised", "rule"));
    assertEquals("SUCCESS", accepted.status());
    IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
        () -> service.run(new RunRequest("需".repeat(100001), "revised", "rule")));
    assertTrue(error.getMessage().contains("100000"));
    verify(client, never()).chat(anyList());
  }

  // ---------------------------------------------------------------- fixtures

  private static String goodEv18Json() throws Exception {
    List<Map<String, Object>> criteria = List.of(
        criterion("AC-1", "登录与锁定", "用户未登录", "使用手机号登录并连续输错验证码",
            "验证码为6位且5分钟内有效；连续输错5次后锁定30分钟",
            "验证码 6 位，5 分钟内有效；连续输错 5 次锁定 30 分钟"),
        criterion("AC-2", "任务创建与评审", "用户已登录", "创建评审任务并设置评审人",
            "正文不超过5000字；可设置1到5名评审人；通知在10分钟内送达；评审人可以选择通过、转交或驳回且驳回原因不少于10个字",
            "评审任务可以设置 1 到 5 名评审人，评审人收到站内通知，通知在 10 分钟内送达"),
        criterion("AC-3", "关闭与导出", "所有评审人已完成", "导出评审记录为 CSV",
            "所有评审人完成后任务关闭且不能再修改，并向创建者发送通知；评审记录保存2年；单次导出不超过10000行；同一任务同一时间只有一名评审人可以编辑评审意见，另一名评审人的编辑被阻止",
            "所有评审人完成后任务关闭，关闭后不能再修改；关闭时向创建者发送通知"));
    List<Map<String, Object>> samples = List.of(
        sample("TS-1", "normal", "手机号登录并输入正确的6位验证码", "登录成功并进入需求评审任务列表",
            "用户可以用手机号登录，验证码 6 位，5 分钟内有效"),
        sample("TS-2", "boundary", "正文输入5000字并导出10000行", "正文保存成功且单次导出不超过10000行",
            "管理员可以导出评审记录为 CSV，单次导出不超过 10000 行"),
        sample("TS-3", "exception", "连续输错5次验证码或正文超过5000字", "锁定30分钟或拒绝保存并提示原因",
            "连续输错 5 次锁定 30 分钟"));
    return MAPPER.writeValueAsString(report(criteria, samples));
  }

  /** 只删掉“10000 行”（AC-3 保留其余约束），模拟模型漏掉导出上限。 */
  private static String missingExportLimitJson() throws Exception {
    Map<String, Object> root = MAPPER.readValue(goodEv18Json(), LinkedHashMap.class);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> criteria = (List<Map<String, Object>>) root.get("acceptanceCriteria");
    criteria.get(2).put("then", "所有评审人完成后任务关闭且不能再修改，并向创建者发送通知；评审记录保存2年");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> samples = (List<Map<String, Object>>) root.get("testSamples");
    samples.get(1).put("expected", "正文保存成功且导出成功");
    return MAPPER.writeValueAsString(root);
  }

  private static Map<String, Object> report(List<Map<String, Object>> criteria, List<Map<String, Object>> samples) {
    Map<String, Object> root = new LinkedHashMap<>();
    root.put("requirementKind", "normal");
    root.put("summary", "已生成需求评审系统的验收标准");
    root.put("acceptanceCriteria", criteria);
    root.put("testSamples", samples);
    root.put("openQuestions", List.of());
    root.put("limits", List.of());
    return root;
  }

  private static Map<String, Object> criterion(String id, String title, String given, String when,
                                               String then, String sourceQuote) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", id);
    row.put("title", title);
    row.put("given", given);
    row.put("when", when);
    row.put("then", then);
    row.put("sourceQuote", sourceQuote);
    row.put("priority", "must");
    return row;
  }

  private static Map<String, Object> sample(String id, String kind, String input, String expected,
                                            String sourceQuote) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", id);
    row.put("kind", kind);
    row.put("input", input);
    row.put("expected", expected);
    row.put("sourceQuote", sourceQuote);
    return row;
  }
}
