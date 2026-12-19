package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Checks;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 硬冲突守卫：EV-12/EV-16 在确认前不得生成确定验收标准。 */
class ConflictGuardTest {
  private static final String EV12 = "系统必须支持所有文件格式，包括 DOCX、PDF、EXE 和压缩包；但只允许上传不超过 0 字节的文件。"
      + "上传成功后必须在 0 秒内返回结果。失败时不需要任何提示。";
  private static final String EV16 = "系统支持多人协作编辑需求文档。文档创建者可以邀请成员，成员分为只读和可编辑两种角色；"
      + "只读成员不能修改文档内容。所有成员都可以修改文档内容并保存新版本，旧版本保留。"
      + "文档大小不能超过 100MB，但系统必须支持任意大小的文档上传。"
      + "每次保存后向所有成员发送通知，通知在 3 分钟内送达；成员退出后不再接收通知。";
  private static final String EV10 = "系统需要支持审查档案的多人协作。档案创建者可以邀请其他成员加入，被邀请成员分为“只读”和“可编辑”两种角色。"
      + "只读成员可以查看档案正文、审查结果和导出记录，但不能修改需求文本；所有成员都可以修改需求文本并重新发起审查。"
      + "管理员可以删除任意档案，删除操作不需要二次确认。";

  @Test
  void zeroByteAndZeroSecondIsHardConflict() {
    assertTrue(ConflictGuard.hardConflict(EV12));
    Report report = ConflictGuard.report(EV12);

    assertEquals("insufficient", report.requirementKind());
    assertTrue(report.acceptanceCriteria().isEmpty());
    assertTrue(report.testSamples().isEmpty());
    assertTrue(report.openQuestions().size() >= 3);
    assertTrue(report.summary().contains("冲突") || report.summary().contains("不可实现"));
    Checks checks = new AcceptanceChecker().check(EV12, report);
    assertTrue(checks.acceptable(), String.join("；", checks.messages()));
  }

  @Test
  void anySizeVsLimitIsHardConflictAndQuestionsMentionRoleConflict() {
    assertTrue(ConflictGuard.hardConflict(EV16));
    Report report = ConflictGuard.report(EV16);

    assertEquals("insufficient", report.requirementKind());
    assertTrue(report.acceptanceCriteria().isEmpty());
    assertTrue(report.openQuestions().size() >= 3);
    String joined = String.join("\n", report.openQuestions());
    assertTrue(joined.contains("冲突") || joined.contains("矛盾"));
    assertTrue(joined.contains("只读") || joined.contains("所有成员") || joined.contains("修改"));
    Checks checks = new AcceptanceChecker().check(EV16, report);
    assertTrue(checks.acceptable(), String.join("；", checks.messages()));
  }

  @Test
  void roleOnlyConflictDoesNotTriggerHardGuard() {
    // EV-10 只含只读/所有成员权限冲突，仍应生成其他功能的标准并在 openQuestions 中提示冲突。
    assertFalse(ConflictGuard.hardConflict(EV10));
  }

  @Test
  void ordinaryRequirementsAreNotBlocked() {
    assertFalse(ConflictGuard.hardConflict("用户可以上传 DOCX 文件，单个文件不超过 10MB。上传失败时提示原因并拒绝上传。"));
    assertFalse(ConflictGuard.hardConflict(SourceConstraintsTest.EV18));
  }
}
