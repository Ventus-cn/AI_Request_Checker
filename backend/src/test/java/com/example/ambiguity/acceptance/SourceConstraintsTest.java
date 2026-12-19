package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.ConstraintCheck;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Criterion;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.TestSample;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 长约束来源清单的规则级测试（对应修复记录 FIX-09 / EV-18）。
 * 数字只有出现在同一条验收标准或样例 expected 中、且带来源句上下文与条件词时才算覆盖。
 */
class SourceConstraintsTest {
  static final String EV18 = "开发一个需求评审系统，支持以下功能：\n"
      + "1. 用户可以用手机号登录，验证码 6 位，5 分钟内有效；连续输错 5 次锁定 30 分钟。\n"
      + "2. 用户可以创建评审任务，填写标题、需求正文和截止日期；正文不超过 5000 字。\n"
      + "3. 评审任务可以设置 1 到 5 名评审人，评审人收到站内通知，通知在 10 分钟内送达。\n"
      + "4. 评审人可以选择通过、驳回或转交；驳回必须填写原因，原因不少于 10 个字。\n"
      + "5. 所有评审人完成后任务关闭，关闭后不能再修改；关闭时向创建者发送通知。\n"
      + "6. 评审记录保存 2 年，创建者可以按状态和日期筛选。\n"
      + "7. 管理员可以导出评审记录为 CSV，单次导出不超过 10000 行。\n"
      + "8. 系统需要保证同一任务同一时间只有一名评审人可以编辑评审意见，避免覆盖。\n"
      + "请根据以上需求生成可执行的验收标准和测试样例。";

  @Test
  void extractsAllNumericConstraintsFromEv18() {
    List<SourceConstraints.Constraint> constraints = SourceConstraints.extract(EV18);
    List<String> tokens = constraints.stream().map(SourceConstraints.Constraint::token).toList();

    assertTrue(tokens.containsAll(List.of("6位", "5分钟", "5次", "30分钟", "5000字",
        "5名", "10分钟", "10个字", "2年", "10000行")), "实际提取：" + tokens);
    SourceConstraints.Constraint export = constraints.stream()
        .filter(c -> c.token().equals("10000行")).findFirst().orElseThrow();
    assertTrue(export.clause().contains("单次导出不超过 10000 行"));
    assertFalse(export.anchors().isEmpty());
  }

  @Test
  void promptBlockListsEveryConstraint() {
    String block = SourceConstraints.promptBlock(EV18);

    assertTrue(block.contains("来源约束清单"));
    assertTrue(block.contains("[10000行]"));
    assertTrue(block.contains("[10个字]"));
    assertTrue(block.contains("数字与单位不得改写或遗漏"));
  }

  @Test
  void sectionNumbersAreNotNumericConstraints() {
    String input = "3.3 个人资料\n用户可以维护昵称和头像。\n3.4 账号安全\n最多保留 5 条登录记录。";
    List<String> tokens = SourceConstraints.extract(input).stream()
        .map(SourceConstraints.Constraint::token).toList();

    assertFalse(tokens.contains("3.3个"), "章节编号“3.3 个人资料”不是“3.3 个”的数值约束：" + tokens);
    assertTrue(tokens.contains("5条"), "正文里的真实数值约束仍应提取：" + tokens);
  }

  @Test
  void numberInUnrelatedCriterionDoesNotCountAsCovered() {
    String input = "正文不超过 5000 字。";
    Report report = report(
        List.of(criterion("AC-1", "标题长度", "编辑标题", "标题长度不超过 5000 字")),
        List.of(sample("TS-1", "normal", "标题长度为 5000 字", "标题可保存")));

    List<ConstraintCheck> rows = SourceConstraints.check(input, report);

    assertFalse(rows.get(0).covered(), "数字出现在无关的标题标准里不应算覆盖正文约束");
    assertNull(rows.get(0).coveredBy());
  }

  @Test
  void losingConditionWordFailsCoverage() {
    String input = "正文不超过 5000 字。";
    Report report = report(
        List.of(criterion("AC-1", "正文长度", "编辑正文", "正文可写入 5000 字")),
        List.of(sample("TS-1", "normal", "正文写入 5000 字", "保存成功")));

    List<ConstraintCheck> rows = SourceConstraints.check(input, report);

    assertFalse(rows.get(0).covered(), "丢失“不超过”的条件表达不应算覆盖");
  }

  @Test
  void coveredByReportsTheMatchingCriterionOrSample() {
    String input = "正文不超过 5000 字。导出不超过 10000 行。";
    Report report = report(
        List.of(criterion("AC-1", "正文长度", "编辑正文", "正文超过 5000 字时拒绝保存")),
        List.of(sample("TS-1", "boundary", "导出 10000 行 CSV", "导出成功且单次导出不超过 10000 行")));

    List<ConstraintCheck> rows = SourceConstraints.check(input, report);

    assertEquals("AC-1", rows.stream().filter(r -> r.token().equals("5000字")).findFirst().orElseThrow().coveredBy());
    assertEquals("TS-1", rows.stream().filter(r -> r.token().equals("10000行")).findFirst().orElseThrow().coveredBy());
  }

  private Report report(List<Criterion> criteria, List<TestSample> samples) {
    return new Report("normal", "ok", criteria, samples, List.of(), List.of());
  }

  private Criterion criterion(String id, String title, String when, String then) {
    return new Criterion(id, title, "系统已就绪", when, then, "来源引用", "must");
  }

  private TestSample sample(String id, String kind, String input, String expected) {
    return new TestSample(id, kind, input, expected, "来源引用");
  }
}
