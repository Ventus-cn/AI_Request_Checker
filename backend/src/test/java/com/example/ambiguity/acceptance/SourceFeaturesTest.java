package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.ConstraintCheck;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Criterion;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.TestSample;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 关键功能来源句覆盖（对应实验 9 EV-10/EV-18 人工复核）。 */
class SourceFeaturesTest {
  private static final String EV10 = "系统需要支持审查档案的多人协作。档案创建者可以邀请其他成员加入，被邀请成员分为“只读”和“可编辑”两种角色。"
      + "只读成员可以查看档案正文、审查结果和导出记录，但不能修改需求文本；所有成员都可以修改需求文本并重新发起审查，修改后生成新的版本，旧版本保留可追溯。"
      + "管理员可以删除任意档案，删除操作不需要二次确认。每次修改后系统应向所有成员发送站内通知，通知在 5 分钟内送达。"
      + "如果成员已退出团队，其历史修改记录仍保留，但不再接收通知。档案的每个版本都必须记录修改人、修改时间和修改内容摘要。"
      + "导出 PDF 时只能导出当前版本，不能导出历史版本。系统应保证档案数据不丢失，所有操作记录保存至少 180 天。";
  private static final String EV18 = SourceConstraintsTest.EV18;

  @Test
  void extractsAdminDeleteRequirementFromEv10() {
    List<SourceFeatures.Feature> features = SourceFeatures.extract(EV10);

    SourceFeatures.Feature deletion = features.stream()
        .filter(f -> f.clause().contains("管理员可以删除任意档案")).findFirst().orElseThrow();
    assertTrue(deletion.label().contains("管理员"));
    assertTrue(deletion.label().contains("删除"));
    assertTrue(deletion.clause().contains("不需要二次确认"));
  }

  @Test
  void missingDeleteFunctionFailsCoverageEvenWhenNumbersCovered() {
    Report report = report(
        List.of(new Criterion("AC-1", "只读成员权限", "用户为只读成员", "查看档案",
            "只读成员可以查看档案正文、审查结果和导出记录，但不能修改需求文本", "原文", "must")),
        List.of(new TestSample("TS-1", "normal", "只读成员查看档案", "可以查看但不能修改需求文本", "原文")));

    List<ConstraintCheck> rows = SourceFeatures.check(EV10, report);

    ConstraintCheck deletion = rows.stream()
        .filter(r -> r.clause().contains("管理员可以删除任意档案")).findFirst().orElseThrow();
    assertFalse(deletion.covered(), "删除功能不在任何 AC/样例中时必须判未覆盖");
  }

  @Test
  void deleteFunctionWithNoSecondConfirmationIsCovered() {
    Report report = report(
        List.of(new Criterion("AC-9", "管理员删除档案", "用户为管理员", "删除任意档案",
            "管理员可以删除任意档案且无需二次确认", "管理员可以删除任意档案，删除操作不需要二次确认", "must")),
        List.of());

    List<ConstraintCheck> rows = SourceFeatures.check(EV10, report);

    ConstraintCheck deletion = rows.stream()
        .filter(r -> r.clause().contains("管理员可以删除任意档案")).findFirst().orElseThrow();
    assertTrue(deletion.covered(), "AC 写明管理员删除任意档案且无需二次确认后应覆盖");
    assertEquals("AC-9", deletion.coveredBy());
  }

  @Test
  void ev18HasNoDeleteClauseInItsInput() {
    List<SourceFeatures.Feature> features = SourceFeatures.extract(EV18);

    assertFalse(features.isEmpty());
    assertTrue(features.stream().noneMatch(f -> f.clause().contains("删除")),
        "EV-18 原始输入没有管理员删除条款，特征清单不应凭空产生该要求");
    assertTrue(features.stream().anyMatch(f -> f.clause().contains("同一时间只有一名评审人")));
  }

  @Test
  void promptBlockListsFunctionalClauses() {
    String block = SourceFeatures.promptBlock(EV10);

    assertTrue(block.contains("关键功能来源句清单"));
    assertTrue(block.contains("管理员可以删除任意档案"));
    assertTrue(block.contains("不得因为合并而整项删除"));
  }

  @Test
  void genericUserRequirementAcceptsVisitorWording() {
    String input = "用户可以修改密码并退出登录。";
    Report report = report(
        List.of(new Criterion("AC-1", "修改密码与退出登录", "访客未登录且拥有学校邮箱或手机号",
            "访客修改密码并退出登录",
            "访客修改密码后旧密码失效，退出登录后回到未登录状态且无法发布商品或提交购买意向",
            "用户可以修改密码并退出登录", "must")),
        List.of());

    List<ConstraintCheck> rows = SourceFeatures.check(input, report);

    assertFalse(rows.isEmpty());
    assertTrue(rows.stream().allMatch(ConstraintCheck::covered),
        "验收标准用“访客”表述同一个人物时，不应再被要求逐字重复“用户”");
  }

  @Test
  void longScopeEnumerationCanBeCoveredAcrossSeveralCriteria() {
    String input = "本期建设包括用户注册与登录、商品发布、商品编辑、商品审核和商品搜索。";
    Report report = report(
        List.of(
            new Criterion("AC-1", "用户注册与登录", "访客", "注册并登录", "用户可以登录", "原文", "must"),
            new Criterion("AC-2", "管理员编辑并审核商品", "用户提交后", "管理员编辑并审核商品", "管理员编辑并审核商品并搜索", "原文", "must")),
        List.of());

    List<ConstraintCheck> rows = SourceFeatures.check(input, report);

    assertFalse(rows.isEmpty());
    assertTrue(rows.stream().allMatch(ConstraintCheck::covered),
        "列举多个模块的范围句允许在全部验收标准中合并覆盖，不应要求硬塞进同一条");
  }

  private Report report(List<Criterion> criteria, List<TestSample> samples) {
    return new Report("normal", "ok", criteria, samples, List.of(), List.of());
  }
}
