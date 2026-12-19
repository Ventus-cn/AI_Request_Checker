package com.example.ambiguity.agent.tool;

import com.example.ambiguity.dto.ReviewDtos.ReviewResponse;
import com.example.ambiguity.service.ReviewService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 助手工具可以直接用界面上的档案编号（number）读取或删除指定档案。 */
class ArchiveNumberToolTest {
  private static ReviewResponse response(UUID id, Map<String, Object> report) {
    return new ReviewResponse(id.toString(), "原始需求", "全面审查", "2026-01-03T00:00:00Z",
        report, List.of(), 1);
  }

  @Test
  void getDetailAcceptsArchiveNumber() {
    UUID id = UUID.randomUUID();
    ReviewService reviews = mock(ReviewService.class);
    when(reviews.idByNumber(2)).thenReturn(id);
    when(reviews.numberOf(id)).thenReturn(2);
    when(reviews.get(id)).thenReturn(response(id, Map.of(
        "riskLevel", "high", "summary", "摘要", "issues", List.of())));

    GetReviewDetailTool tool = new GetReviewDetailTool(reviews);
    Map<String, Object> args = ArgumentValidator.validate(tool.spec(), Map.of("number", 2));
    Map<String, Object> result = tool.execute(args);

    assertEquals(2, result.get("number"));
    assertEquals(id.toString(), result.get("id"));
    assertEquals("high", result.get("riskLevel"));
    verify(reviews).idByNumber(2);
  }

  @Test
  void deleteAcceptsArchiveNumberAndDescribesIt() {
    UUID id = UUID.randomUUID();
    ReviewService reviews = mock(ReviewService.class);
    when(reviews.idByNumber(2)).thenReturn(id);
    when(reviews.get(id)).thenReturn(response(id, Map.of(
        "riskLevel", "high", "summary", "要删除的档案摘要", "issues", List.of())));

    DeleteReviewTool tool = new DeleteReviewTool(reviews);
    Map<String, Object> args = ArgumentValidator.validate(tool.spec(), Map.of("number", 2));
    String impact = tool.describeImpact(args);
    Map<String, Object> result = tool.execute(args);

    assertTrue(impact.contains("2 号档案"));
    assertEquals(true, result.get("deleted"));
    verify(reviews).delete(id);
  }

  @Test
  void invalidArchiveNumberIsReportedAsNotFound() {
    ReviewService reviews = mock(ReviewService.class);
    when(reviews.idByNumber(99)).thenThrow(new NoSuchElementException("档案编号 99 不存在，当前共 3 份档案"));

    GetReviewDetailTool tool = new GetReviewDetailTool(reviews);
    Map<String, Object> args = ArgumentValidator.validate(tool.spec(), Map.of("number", 99));
    ToolException error = assertThrows(ToolException.class, () -> tool.execute(args));
    assertEquals(ToolException.NOT_FOUND, error.errorType());
    assertTrue(error.getMessage().contains("99"));
  }

  @Test
  void requiresEitherIdOrNumber() {
    GetReviewDetailTool tool = new GetReviewDetailTool(mock(ReviewService.class));
    Map<String, Object> args = ArgumentValidator.validate(tool.spec(), Map.of());
    ToolException error = assertThrows(ToolException.class, () -> tool.execute(args));
    assertEquals(ToolException.ARG_INVALID, error.errorType());
    assertTrue(error.getMessage().contains("number"));
  }

  @Test
  void getDetailReturnsCompleteIssueFieldsPageByPage() {
    UUID id = UUID.randomUUID();
    ReviewService reviews = mock(ReviewService.class);
    List<Map<String, Object>> issues = new ArrayList<>();
    for (int i = 1; i <= 3; i++) issues.add(issue("ISSUE-00" + i));
    when(reviews.idByNumber(2)).thenReturn(id);
    when(reviews.numberOf(id)).thenReturn(2);
    when(reviews.get(id)).thenReturn(response(id, Map.of(
        "riskLevel", "high", "summary", "摘要", "issues", issues)));

    GetReviewDetailTool tool = new GetReviewDetailTool(reviews);
    Map<String, Object> first = tool.execute(ArgumentValidator.validate(tool.spec(),
        Map.of("number", 2, "page", 1, "pageSize", 2)));

    assertEquals(3, first.get("issueCount"));
    assertEquals(2, first.get("pageCount"));
    assertEquals(2, first.get("returned"));
    assertEquals(true, first.get("hasMore"));
    assertEquals(2, first.get("nextPage"));
    List<Map<String, Object>> firstRows = (List<Map<String, Object>>) first.get("issues");
    assertEquals("ISSUE-001", firstRows.get(0).get("id"));
    assertTrue(firstRows.get(0).containsKey("missingConditions"));
    assertTrue(firstRows.get(0).containsKey("questions"));
    assertTrue(firstRows.get(0).containsKey("acceptanceCriteria"));
    assertTrue(firstRows.get(0).containsKey("relatedRoles"));
    assertEquals("高", firstRows.get(0).get("severityLabel"));
    assertEquals("模糊表达", firstRows.get(0).get("typeLabel"));
    assertEquals("缺少阈值时无法验收", firstRows.get(0).get("explanation"));
    assertEquals("高：规则不明确会导致返工", firstRows.get(0).get("reworkRisk"));

    Map<String, Object> second = tool.execute(ArgumentValidator.validate(tool.spec(),
        Map.of("number", 2, "page", 2, "pageSize", 2)));

    assertEquals(1, second.get("returned"));
    assertEquals(false, second.get("hasMore"));
    assertNull(second.get("nextPage"));
    assertEquals("ISSUE-003", ((List<?>) second.get("issues")).get(0) instanceof Map<?, ?> row
        ? row.get("id") : null);
  }

  private static Map<String, Object> issue(String id) {
    Map<String, Object> issue = new LinkedHashMap<>();
    issue.put("id", id);
    issue.put("type", "ambiguous_term");
    issue.put("severity", "high");
    issue.put("quote", "系统应当合理分配");
    issue.put("location", "核心需求");
    issue.put("explanation", "缺少阈值时无法验收");
    issue.put("missingConditions", List.of("缺少时间阈值"));
    issue.put("questions", List.of("阈值是多少？"));
    issue.put("acceptanceCriteria", List.of("分配时间不超过 5 分钟"));
    issue.put("relatedRoles", List.of("产品经理", "测试"));
    issue.put("reworkRisk", "高：规则不明确会导致返工");
    return issue;
  }
}
