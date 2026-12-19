package com.example.ambiguity.agent.tool;

import com.example.ambiguity.service.ReviewService;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 写操作工具：按 UUID 或界面上的档案编号删除一条审查档案。
 * 属于修改数据的调用，必须由 Harness 暂停并取得用户确认后才能执行。
 */
@Component
public class DeleteReviewTool implements Tool {
  private final ReviewService reviews;

  public DeleteReviewTool(ReviewService reviews) {
    this.reviews = reviews;
  }

  @Override
  public ToolSpec spec() {
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("id", Map.of("type", "string", "pattern", "^[0-9a-fA-F-]{36}$",
        "description", "要删除的档案 UUID；与 number 二选一"));
    properties.put("number", Map.of("type", "integer", "minimum", 1,
      "description", "要删除的档案编号（按创建时间从早到晚，1 为最早一份）；与 id 二选一"));
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.of());
    schema.put("additionalProperties", false);
    return new ToolSpec("delete_review", "删除一条审查档案（写操作）。可以用档案编号 number 或 UUID id 指定；执行前必须由用户确认，确认前不得调用。", schema);
  }

  @Override
  public boolean requiresConfirmation() {
    return true;
  }

  @Override
  public String describeImpact(Map<String, Object> args) {
    try {
      UUID uuid = resolveId(args);
      var review = reviews.get(uuid);
      String id = uuid.toString();
      int number = args.get("number") instanceof Number n ? n.intValue() : reviews.numberOf(uuid);
      String summary = String.valueOf(review.report().getOrDefault("summary", ""));
      if (summary.length() > 60) summary = summary.substring(0, 60) + "…";
      return "将永久删除 " + (number > 0 ? number + " 号档案" : "档案 " + id.substring(0, 8))
          + "（创建于 " + review.createdAt() + "，摘要：" + summary + "），删除后编号会重排，且不可恢复。";
    } catch (Exception e) {
      return "将永久删除指定档案，删除后编号会重排，且不可恢复。";
    }
  }

  @Override
  public Map<String, Object> execute(Map<String, Object> args) {
    UUID id = resolveId(args);
    try {
      reviews.delete(id);
    } catch (NoSuchElementException e) {
      throw new ToolException(ToolException.NOT_FOUND, "审查记录不存在：" + id);
    }
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("deleted", true);
    result.put("id", id.toString());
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
}
