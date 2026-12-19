package com.example.ambiguity.dto;

import java.util.*;

public final class ReviewDtos {
  private ReviewDtos() {}
  public record ReviewRequest(String text, String mode, String promptVersion, DocumentSource document) {
    public ReviewRequest(String text, String mode) { this(text, mode, "revised", null); }
    public ReviewRequest(String text, String mode, String promptVersion) { this(text, mode, promptVersion, null); }
  }
  public record FollowUpRequest(String question) {}
  public record DocumentSource(String fileName, int visualCount, int recognizedVisuals, String visualKind,
                               List<String> warnings, int promptTokens, int completionTokens, int totalTokens) {}
  public record ParseResponse(String fileName, String text, int characters, DocumentSource document) {}
  /** currentVersion 从 1 开始；versions 只含历史版本（当前版本是 report）。 */
  public record ReviewResponse(String id, String text, String mode, String createdAt, Map<String,Object> report, List<Map<String,Object>> versions, int currentVersion) {}
  /** number 是界面上显示的档案编号：按创建时间从早到晚从 1 开始（最早为 1），删除后自动重排。 */
  public record HistoryItem(int number, String id, String createdAt, String summary, String riskLevel, Map<String,Object> counts) {}
}
