package com.example.ambiguity.service;

import com.example.ambiguity.dto.ReviewDtos.HistoryItem;
import com.example.ambiguity.model.Review;
import com.example.ambiguity.repository.ReviewRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 列表最新在前；档案编号按创建时间从早到晚动态计算（最早为 1），删除后重排为连续的 1..N。 */
class ArchiveNumberTest {
  private static final String REPORT =
      "{\"summary\":\"s\",\"riskLevel\":\"low\",\"counts\":{\"high\":0,\"medium\":0,\"low\":0},\"issues\":[]}";

  private static Review review(UUID id, String text, String createdAt) {
    Review review = mock(Review.class);
    when(review.getId()).thenReturn(id);
    when(review.getText()).thenReturn(text);
    when(review.getCreatedAt()).thenReturn(Instant.parse(createdAt));
    when(review.getReportJson()).thenReturn(REPORT);
    return review;
  }

  @Test
  void newestStaysOnTopWhileNumbersFollowChronologicalOrderAndRecomputeAfterDeletion() {
    UUID oldestId = UUID.randomUUID();
    UUID middleId = UUID.randomUUID();
    UUID newestId = UUID.randomUUID();
    List<Review> rows = new ArrayList<>(List.of(
        review(oldestId, "oldest", "2026-01-01T00:00:00Z"),
        review(middleId, "middle", "2026-01-02T00:00:00Z"),
        review(newestId, "newest", "2026-01-03T00:00:00Z")));

    ReviewRepository repo = mock(ReviewRepository.class);
    when(repo.findAll()).thenAnswer(invocation -> new ArrayList<>(rows));
    ReviewService service = new ReviewService(repo, mock(AiReviewService.class));

    List<HistoryItem> before = service.history();
    assertEquals(List.of(3, 2, 1), before.stream().map(HistoryItem::number).toList());
    assertEquals("newest", before.get(0).summary());
    assertEquals("oldest", before.get(2).summary());
    assertEquals(oldestId, service.idByNumber(1));
    assertEquals(middleId, service.idByNumber(2));
    assertEquals(2, service.numberOf(middleId));

    // 删除原来的 2 号档案后，原 3 号变成 2 号，编号保持连续。
    rows.removeIf(row -> row.getId().equals(middleId));
    List<HistoryItem> after = service.history();
    assertEquals(List.of(2, 1), after.stream().map(HistoryItem::number).toList());
    assertEquals("newest", after.get(0).summary());
    assertEquals("oldest", after.get(1).summary());
    assertEquals(newestId.toString(), after.get(0).id());
    assertEquals(newestId, service.idByNumber(2));
    assertThrows(NoSuchElementException.class, () -> service.idByNumber(3));
  }
}
