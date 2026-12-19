package com.example.ambiguity.agent.tool;

import com.example.ambiguity.dto.ReviewDtos.ReviewResponse;
import com.example.ambiguity.service.ReviewService;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 只读工具：按 UUID 或界面上的档案编号读取单条审查档案的当前审查报告。
 * 问题清单按页返回完整字段，避免一次性返回过长导致上下文被截断。
 */
@Component
public class GetReviewDetailTool implements Tool {
  private static final int DEFAULT_PAGE_SIZE = 20;
  private static final int MAX_PAGE_SIZE = 20;
  private static final Map<String, String> TYPE_LABELS = Map.ofEntries(
      Map.entry("ambiguous_term", "模糊表达"),
      Map.entry("missing_boundary", "边界缺口"),
      Map.entry("conflict", "需求冲突"),
      Map.entry("permission", "角色权限"),
      Map.entry("testability", "可测试性"),
      Map.entry("security", "安全风险"),
      Map.entry("operational", "运营异常"),
      Map.entry("out_of_scope", "超出任务范围"));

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
    properties.put("page", Map.of("type", "integer", "minimum", 1, "default", 1,
        "description", "问题清单页码，从 1 开始；默认 1"));
    properties.put("pageSize", Map.of("type", "integer", "minimum", 1, "maximum", MAX_PAGE_SIZE,
        "default", DEFAULT_PAGE_SIZE, "description", "每页问题数，1-20，默认 20"));
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.of());
    schema.put("additionalProperties", false);
    return new ToolSpec("get_review_detail",
        "读取单条审查档案的当前审查报告摘要、风险计数和分页问题明细。可以用档案编号 number 或 UUID id 指定。"
            + "每条问题包含位置、原文引用、解释、缺失条件、待确认问题、验收标准、相关角色和返工风险。"
            + "列举全部问题、逐条给解决方法/整改建议时必须用本工具读完全部页："
            + "先默认 page=1；返回 hasMore=true 时，必须用 page=nextPage 继续，直到 hasMore=false，"
            + "不得只读第一页就声称已汇总全部问题。",
        schema);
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
    int page = args.get("page") instanceof Number n ? n.intValue() : 1;
    int pageSize = args.get("pageSize") instanceof Number n ? n.intValue() : DEFAULT_PAGE_SIZE;

    List<Map<String, Object>> allIssues = new ArrayList<>();
    if (report.get("issues") instanceof List<?> list) {
      for (Object value : list) {
        if (value instanceof Map<?, ?> issue) allIssues.add(issueRow(issue));
      }
    }
    int total = allIssues.size();
    int pageCount = total == 0 ? 0 : (total + pageSize - 1) / pageSize;
    int from = Math.min((page - 1) * pageSize, total);
    int to = Math.min(from + pageSize, total);
    List<Map<String, Object>> pageIssues = new ArrayList<>(allIssues.subList(from, to));

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("number", args.get("number") instanceof Number n ? n.intValue() : reviews.numberOf(id));
    result.put("id", review.id());
    result.put("mode", review.mode());
    result.put("createdAt", review.createdAt());
    result.put("riskLevel", report.getOrDefault("riskLevel", "low"));
    result.put("summary", text(report.get("summary")));
    result.put("counts", counts(allIssues));
    result.put("versionCount", review.currentVersion());
    result.put("issueCount", total);
    result.put("page", page);
    result.put("pageSize", pageSize);
    result.put("pageCount", pageCount);
    result.put("returned", pageIssues.size());
    result.put("hasMore", to < total);
    result.put("nextPage", to < total ? page + 1 : null);
    result.put("issues", pageIssues);
    if (total > 0 && page > pageCount) {
      result.put("hint", "page 超过总页数 " + pageCount + "；问题共 " + total + " 条，请从 page=1 开始逐页读取。");
    }
    return result;
  }

  private Map<String, Object> issueRow(Map<?, ?> issue) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", issue.get("id"));
    row.put("type", issue.get("type"));
    row.put("typeLabel", TYPE_LABELS.getOrDefault(String.valueOf(issue.get("type")), String.valueOf(issue.get("type"))));
    row.put("severity", issue.get("severity"));
    row.put("severityLabel", severityLabel(issue.get("severity")));
    row.put("location", issue.get("location"));
    row.put("quote", issue.get("quote"));
    row.put("explanation", issue.get("explanation"));
    row.put("missingConditions", list(issue.get("missingConditions")));
    row.put("questions", list(issue.get("questions")));
    row.put("acceptanceCriteria", list(issue.get("acceptanceCriteria")));
    row.put("relatedRoles", list(issue.get("relatedRoles")));
    row.put("reworkRisk", issue.get("reworkRisk"));
    return row;
  }

  private static Map<String, Integer> counts(List<Map<String, Object>> issues) {
    int high = 0, medium = 0, low = 0;
    for (Map<String, Object> issue : issues) {
      switch (String.valueOf(issue.get("severity"))) {
        case "high" -> high++;
        case "medium" -> medium++;
        default -> low++;
      }
    }
    Map<String, Integer> counts = new LinkedHashMap<>();
    counts.put("high", high);
    counts.put("medium", medium);
    counts.put("low", low);
    return counts;
  }

  private static String severityLabel(Object severity) {
    return switch (String.valueOf(severity)) {
      case "high" -> "高";
      case "medium" -> "中";
      case "low" -> "低";
      default -> String.valueOf(severity);
    };
  }

  private static List<?> list(Object value) {
    return value instanceof List<?> list ? list : List.of();
  }

  private static String text(Object value) {
    return value == null ? "" : String.valueOf(value);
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
