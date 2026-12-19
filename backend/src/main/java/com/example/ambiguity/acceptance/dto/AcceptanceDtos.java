package com.example.ambiguity.acceptance.dto;

import java.util.List;

public final class AcceptanceDtos {
  private AcceptanceDtos() {}

  public record RunRequest(String text, String promptVersion, String mode) {}

  public record Criterion(String id, String title, String given, String when, String then,
                          String sourceQuote, String priority) {}

  public record TestSample(String id, String kind, String input, String expected, String sourceQuote) {}

  public record Report(String requirementKind, String summary,
                       List<Criterion> acceptanceCriteria,
                       List<TestSample> testSamples,
                       List<String> openQuestions,
                       List<String> limits) {}

  public record Usage(int promptTokens, int completionTokens, int totalTokens) {}

  /** 一条来源约束的覆盖结果：coveredBy 为覆盖它的 AC/TS 编号，未覆盖时为 null。 */
  public record ConstraintCheck(String token, String clause, boolean covered, String coveredBy) {}

  public record Checks(boolean schemaOk, boolean groundingOk, boolean structureOk,
                       boolean coverageOk, List<String> messages, List<ConstraintCheck> constraints,
                       List<ConstraintCheck> features) {
    public Checks {
      messages = messages == null ? List.of() : messages;
      constraints = constraints == null ? List.of() : constraints;
      features = features == null ? List.of() : features;
    }

    /** 兼容旧调用与旧任务快照（旧 JSON 没有 constraints 字段）。 */
    public Checks(boolean schemaOk, boolean groundingOk, boolean structureOk,
                  boolean coverageOk, List<String> messages) {
      this(schemaOk, groundingOk, structureOk, coverageOk, messages, List.of(), List.of());
    }

    /** 兼容只带 numeric constraints 的调用。 */
    public Checks(boolean schemaOk, boolean groundingOk, boolean structureOk,
                  boolean coverageOk, List<String> messages, List<ConstraintCheck> constraints) {
      this(schemaOk, groundingOk, structureOk, coverageOk, messages, constraints, List.of());
    }

    public boolean acceptable() {
      return schemaOk && groundingOk && structureOk && coverageOk;
    }
  }

  /**
   * errorCode 与任务层共用同一套错误码：
   * INPUT_INVALID / SCOPE_REJECTED / MODEL_TIMEOUT / MODEL_UNAVAILABLE / MODEL_ERROR /
   * OUTPUT_INVALID / CHECK_FAILED / CANCELLED。
   */
  public record RunResponse(String runId, String status, String promptVersion, String model,
                            long durationMs, Usage usage, Report report, Checks checks,
                            int attempts, String error, String errorCode) {}
}
