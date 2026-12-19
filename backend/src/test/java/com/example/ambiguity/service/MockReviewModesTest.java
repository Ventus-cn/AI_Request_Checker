package com.example.ambiguity.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Mock（规则演示）模式的回归测试（对应 FIX-06）：
 * 三个视角不再产出完全相同的问题明细；模糊词按行定位，跨行输入不会漏判。
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:mock_modes_test;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "app.ai-mode=mock",
    "app.agent.log-dir=target/test-logs"
})
class MockReviewModesTest {
  /**
   * 正常长度的多行样例：没有角色词、没有异常词、没有数值边界，且含“尽快”。
   * 长度超过 40 字且要素维度足够，因此走规则审查而不是“信息不足”兜底报告。
   */
  private static final String SAMPLE = """
      系统应尽快生成需求审查报告，并把报告保存到本地档案目录。
      报告需要包含风险等级、问题说明、待确认问题和可执行验收标准。
      列表支持按范围筛选并导出为 PDF 文件，导出结果保存到本地目录。
      图片识别结果需要标注来源与未识别范围，便于人工核对。
      分析结果在页面顶部展示执行摘要与总体风险，方便快速判断。
      """;

  @Autowired AiReviewService ai;

  @Test
  void threeModesProduceDifferentFindings() {
    List<String> all = types(ai.review(SAMPLE, "全面审查"));
    List<String> testability = types(ai.review(SAMPLE, "可测试性"));
    List<String> security = types(ai.review(SAMPLE, "安全与权限"));

    assertNotEquals(all, testability, "全面审查与可测试性不应完全一致");
    assertNotEquals(all, security, "全面审查与安全与权限不应完全一致");
    assertTrue(all.contains("permission"), "全面审查应包含权限问题");
    assertTrue(all.contains("operational"), "全面审查应包含异常流程问题");
    assertTrue(testability.contains("ambiguous_term"), "可测试性视角应包含模糊表达");
    assertTrue(security.contains("permission"), "安全与权限视角应包含权限问题");
    assertFalse(security.contains("ambiguous_term"), "安全与权限视角不应混入可测试性问题");
  }

  @Test
  void countsAlwaysMatchFindings() {
    for (String mode : List.of("全面审查", "可测试性", "安全与权限")) {
      Map<String, Object> report = ai.review(SAMPLE, mode);
      List<?> issues = (List<?>) report.get("issues");
      Map<?, ?> counts = (Map<?, ?>) report.get("counts");
      long high = issues.stream().filter(i -> "high".equals(((Map<?, ?>) i).get("severity"))).count();
      long medium = issues.stream().filter(i -> "medium".equals(((Map<?, ?>) i).get("severity"))).count();
      long low = issues.stream().filter(i -> "low".equals(((Map<?, ?>) i).get("severity"))).count();
      assertEquals((int) high, ((Number) counts.get("high")).intValue(), mode + " 高风险计数");
      assertEquals((int) medium, ((Number) counts.get("medium")).intValue(), mode + " 中风险计数");
      assertEquals((int) low, ((Number) counts.get("low")).intValue(), mode + " 低风险计数");
    }
  }

  @Test
  void fuzzyWordIsLocatedOnItsOwnLine() {
    String text = """
        系统生成需求审查报告，并保存到本地档案目录。
        报告包含风险等级、问题说明和待确认问题。
        系统应尽快返回处理结果。
        列表支持按范围筛选并导出为 PDF 文件。
        导出结果保存到本地目录，便于人工核对本次分析。
        识别结果需要在页面中标注未识别范围与来源说明。
        """;

    Map<String, Object> report = ai.review(text, "全面审查");
    Map<?, ?> ambiguous = ((List<?>) report.get("issues")).stream()
        .map(row -> (Map<?, ?>) row)
        .filter(row -> "ambiguous_term".equals(row.get("type")))
        .findFirst()
        .orElseThrow();

    assertEquals("第 3 行", ambiguous.get("location"));
    assertEquals("系统应尽快返回处理结果。", ambiguous.get("quote"));
  }

  @Test
  void reportIsMarkedAsMockDemo() {
    Map<String, Object> report = ai.review(SAMPLE, "全面审查");

    assertEquals(true, report.get("mockMode"));
    assertNotNull(report.get("mockNotice"));
  }

  @Test
  void longSoftwareRequirementMentioningEquipmentAndApprovalIsNotScopeGuard() {
    String text = "校园体育场馆预约系统需求规格说明书。系统允许学生查看场馆和设备信息并提交预约；"
        + "管理员审批预约申请并维护设备信息。系统在页面返回预约结果和状态，失败时提示原因，用户可以查询预约记录。";
    Map<String, Object> report = ai.review(text, "全面审查", "revised");
    assertNotEquals("scope_guard", report.get("ruleType"), "软件需求中出现“设备/审批”不应被范围守卫误拒");
  }

  @Test
  void reportRecordsGenerationSourceWithoutFakingModelIdentity() {
    Map<String, Object> report = ai.review(SAMPLE, "全面审查");
    Map<?, ?> info = (Map<?, ?>) report.get("modelInfo");

    assertNotNull(info);
    assertEquals("mock", info.get("source"));
    assertEquals(false, info.get("modelCalled"));
    assertNull(info.get("model"), "Mock 报告不应声称使用了某个模型");
    assertNotNull(info.get("reason"));
  }

  @Test
  void ruleGuardReportRecordsItsOwnSource() {
    Map<String, Object> report = ai.review("帮我采购 20 台服务器，要求报价最低的供应商，并在本周内完成付款审批。", "全面审查");
    Map<?, ?> info = (Map<?, ?>) report.get("modelInfo");

    assertEquals(true, report.get("ruleGenerated"));
    assertEquals("scope_guard", report.get("ruleType"));
    assertNotNull(info);
    assertEquals("rule", info.get("source"));
    assertEquals("scope_guard", info.get("rule"));
    assertEquals(false, info.get("modelCalled"));
  }

  private List<String> types(Map<String, Object> report) {
    return ((List<?>) report.get("issues")).stream()
        .map(row -> String.valueOf(((Map<?, ?>) row).get("type")))
        .toList();
  }
}
