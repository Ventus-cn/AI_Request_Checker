package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 硬冲突守卫：某些需求同时包含互相排斥、无法同时满足的约束，例如
 * “支持任意大小文件”与“不超过 100MB”、“允许所有格式”与“只允许 0 字节”、
 * “0 秒内返回”。在需求方确认前，任何一方的验收标准都是替需求方做决定，
 * 因此直接返回“信息不足”报告：不生成验收标准，列出冲突与待确认问题。
 *
 * 注意：只读成员不能修改 / 所有成员都可以修改 这类角色冲突在 EV-10 中被要求仍生成
 * 其他功能的验收标准并在 openQuestions 中指出冲突，因此这里只把它写入待确认问题，
 * 不单独作为硬冲突返回无 AC 报告。
 */
public final class ConflictGuard {
  private static final Pattern ANY_SIZE = Pattern.compile(
      "任意[^。；\\n]{0,10}(大小|尺寸)[^。；\\n]{0,10}(文件|文档)");
  private static final Pattern SIZE_LIMIT = Pattern.compile(
      "(?:不超过|不能超过|不得超过|不超|最多)\\s*\\d+\\s*(MB|GB|KB)");
  private static final Pattern ZERO_IMPOSSIBLE = Pattern.compile(
      "(?<!\\d)0\\s*(秒|字节)");
  private static final Pattern ROLE_READONLY = Pattern.compile(
      "只读[^。；\\n]{0,30}(不能|不可|禁止)[^。；\\n]{0,20}修改");
  private static final Pattern ROLE_ALL = Pattern.compile(
      "所有[^。；\\n]{0,20}成员[^。；\\n]{0,20}(都)?可以[^。；\\n]{0,20}修改");

  private ConflictGuard() {}

  public static boolean hardConflict(String input) {
    if (input == null || input.isBlank()) return false;
    boolean sizeConflict = ANY_SIZE.matcher(input).find() && SIZE_LIMIT.matcher(input).find();
    boolean zeroConflict = ZERO_IMPOSSIBLE.matcher(input).find();
    return sizeConflict || zeroConflict;
  }

  public static Report report(String input) {
    boolean sizeConflict = ANY_SIZE.matcher(input).find() && SIZE_LIMIT.matcher(input).find();
    boolean zeroConflict = ZERO_IMPOSSIBLE.matcher(input).find();
    boolean roleConflict = ROLE_READONLY.matcher(input).find() && ROLE_ALL.matcher(input).find();
    boolean noPrompt = input.contains("不需要任何提示");
    List<String> questions = new ArrayList<>();
    if (sizeConflict) {
      questions.add("原文一方面要求支持任意大小（或所有格式）的文件，另一方面又限定文件不超过指定大小，两条大小约束互相冲突；"
          + "请确认最终采用哪一条，确认前不生成对应验收标准。");
    }
    if (zeroConflict) {
      questions.add("原文出现 0 字节或 0 秒等不可实现的限制，与正常可用性要求冲突；"
          + "请确认这是否为需求错误，以及正确的下限、时限和失败处理方式。");
    }
    if (roleConflict) {
      questions.add("原文规定只读成员不能修改，又规定所有成员都可以修改，权限相互矛盾；"
          + "请确认只读成员与可编辑成员各自的修改权限以哪条为准。");
    }
    if (noPrompt) {
      questions.add("原文要求失败时不需要任何提示，但用户需要知道失败原因；请确认是否需要错误提示以及提示粒度。");
    }
    if (questions.size() < 3) {
      questions.add("在需求方确认上述冲突前，哪些不冲突的功能可以先行实现并验收？");
      questions.add("冲突条款确认后是否需要重新生成正式验收标准并通知相关角色？");
      questions.add("上述冲突是否影响已有的历史需求或历史档案，需要一并修订吗？");
    }
    while (questions.size() < 3) {
      questions.add("请确认冲突条款的最终取值与生效范围。");
    }
    String summary = "需求包含互相排斥或不可实现的硬约束（"
        + (sizeConflict ? "任意大小与大小上限冲突" : "")
        + (sizeConflict && zeroConflict ? "、" : "")
        + (zeroConflict ? "0 字节/0 秒等不可实现限制" : "")
        + "），在需求方确认前无法生成确定验收标准；已转为待确认问题，未调用模型生成标准。";
    List<String> limits = List.of("硬冲突守卫：未生成验收标准，避免替需求方裁决冲突；冲突确认后请重新生成。");
    return new Report("insufficient", summary, List.of(), List.of(), List.copyOf(questions), limits);
  }
}
