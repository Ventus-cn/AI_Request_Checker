package com.example.ambiguity.agent.tool;

import com.example.ambiguity.dto.ReviewDtos.ReviewResponse;
import com.example.ambiguity.service.ReviewService;
import org.junit.jupiter.api.Test;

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
}
