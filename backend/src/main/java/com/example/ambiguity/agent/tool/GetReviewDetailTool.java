package com.example.ambiguity.agent.tool;

import com.example.ambiguity.dto.ReviewDtos.ReviewResponse;
import com.example.ambiguity.service.ReviewService;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 只读工具：按 UUID 或界面上的档案编号读取单条审查档案的摘要与问题明细（字段截断，避免上下文膨胀）。
 */
@Component
public class GetReviewDetailTool implements Tool {
  private final ReviewService reviews;

  public GetReviewDetailTool(ReviewService reviews) {
    this.reviews = reviews;
  }

  @Override
  public ToolSpec spec() {
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("id", Map.of("type", "string", "pattern", "^[0-9a-fA-F-]{36}$",
        "description", "审查档案 UUID；与 number 二选一"));
    properties.put("number", Map.of("type", "integer", "minimum", 1,
      "description", "界面上的档案编号（按创建时间从早到晚，1 为最早一份）；与 id 二选一。用户用“第 2 份档案”指代时直接传 2"));
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.of());
    schema.put("additionalProperties", false);
    return new ToolSpec("get_review_detail", "读取单条审查档案的摘要、风险等级和问题明细。可以用档案编号 number 或 UUID id 指定；编号按创建时间从早到晚，1 为最早。", schema);
  }

  @Override
  public Map<String, Object> execute(Map<String, Object> args) {
    UUID id = resolveId(args);
    ReviewResponse review;
    try {
      review = reviews.get(id);
    } catch (NoSuchElementException e) {
      throw new ToolException(ToolException.NOT_FOUND, "审查记录不存在：" + id);
    }
    Map<String, Object> report = review.report();

    List<Map<String, Object>> issues = new ArrayList<>();
    if (report.get("issues") instanceof List<?> list) {
      for (Object value : list) {
        if (!(value instanceof Map<?, ?> issue)) continue;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", issue.get("id"));
        row.put("type", issue.get("type"));
        row.put("severity", issue.get("severity"));
        row.put("quote", truncate(issue.get("quote"), 120));
        row.put("explanation", truncate(issue.get("explanation"), 200));
        row.put("questions", firstOf(issue.get("questions"), 3));
        row.put("acceptanceCriteria", firstOf(issue.get("acceptanceCriteria"), 3));
        issues.add(row);
      }
    }

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("number", args.get("number") instanceof Number n ? n.intValue() : reviews.numberOf(id));
    result.put("id", review.id());
    result.put("mode", review.mode());
    result.put("createdAt", review.createdAt());
    result.put("riskLevel", report.getOrDefault("riskLevel", "low"));
    result.put("summary", truncate(report.get("summary"), 300));
    result.put("versionCount", review.versions().size() + 1);
    result.put("issueCount", issues.size());
    result.put("issues", issues);
    return result;
  }

  private UUID resolveId(Map<String, Object> args) {
    Integer number = args.get("number") instanceof Number n ? n.intValue() : null;
    String rawId = args.get("id") instanceof String s ? s : null;
    if (number == null && (rawId == null || rawId.isBlank())) {
      throw new ToolException(ToolException.ARG_INVALID, "必须提供 id 或 number（档案编号）");
    }
    if (number != null && rawId != null && !rawId.isBlank()) {
      throw new ToolException(ToolException.ARG_INVALID, "id 与 number 只能提供一个");
    }
    if (number != null) {
      try {
        return reviews.idByNumber(number);
      } catch (NoSuchElementException e) {
        throw new ToolException(ToolException.NOT_FOUND, e.getMessage());
      }
    }
    try {
      return UUID.fromString(rawId);
    } catch (IllegalArgumentException e) {
      throw new ToolException(ToolException.ARG_INVALID, "id 必须是 UUID：" + rawId);
    }
  }

  private static String truncate(Object value, int max) {
    String text = value == null ? "" : String.valueOf(value);
    return text.length() <= max ? text : text.substring(0, max) + "…";
  }

  private static List<?> firstOf(Object value, int max) {
    if (!(value instanceof List<?> list) || list.isEmpty()) return List.of();
    return list.subList(0, Math.min(max, list.size()));
  }
}
