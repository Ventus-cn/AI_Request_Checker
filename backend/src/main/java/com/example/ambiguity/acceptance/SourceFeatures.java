package com.example.ambiguity.acceptance;

import com.example.ambiguity.acceptance.dto.AcceptanceDtos.ConstraintCheck;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Criterion;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.Report;
import com.example.ambiguity.acceptance.dto.AcceptanceDtos.TestSample;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 关键功能来源句清单：解决“只覆盖数字约束、遗漏权限/删除/关闭等非数值功能”的问题
 * （例如 EV-10 的“管理员可以删除任意档案，删除操作不需要二次确认”）。
 *
 * 提取策略刻意保守：
 * - 以句号/分号/换行分句（逗号不拆），跳过含数字+单位的句子（由 SourceConstraints 负责）；
 * - 句子必须包含角色/强条件与关键动作，才会成为必覆盖项；
   * - 角色冲突句（只读成员不能修改 vs 所有成员都可以修改）不作为必覆盖项，交由冲突提示处理；
   * - 核验优先要求所有关键词组出现在同一条验收标准的 title/given/when/then 或同一条测试样例 expected 中；
   *   对于列举多个模块的“本期建设包括……”这类范围句，允许同一条无法容纳时，
   *   在全部验收标准与样例答案的合集里找齐全部关键词组，避免整项范围功能被误判漏掉。
 *
 * 这是确定性的关键词/正则检查，不是语义理解；目的是抓住整项功能被漏掉的情况，
 * 更细的条件与同义表达仍由人工核验。
 */
public final class SourceFeatures {
  private record Term(String name, Pattern pattern) {}
  private record Group(String kind, String name, Pattern pattern) {}

  private static final Pattern NUM_UNIT = Pattern.compile(
      "\\d+(?:\\.\\d+)?\\s*(个字|字|位|名|人|秒|分钟|小时|天|年|MB|GB|KB|次|条|个|行|%|元|万元)");
  private static final Pattern ROLE_READONLY = Pattern.compile(
      "只读成员[^。；\\n]{0,30}(不能|不可|禁止)[^。；\\n]{0,20}修改");
  private static final Pattern ROLE_ALL = Pattern.compile(
      "所有成员[^。；\\n]{0,20}(都)?可以[^。；\\n]{0,20}修改");
  private static final Set<String> SPECIFIC_ROLES = Set.of(
      "管理员", "只读成员", "可编辑成员", "所有成员", "创建者", "评审人", "审批人",
      "访客", "审核员", "负责人", "用户", "医生", "患者", "学生", "教师", "商家", "居民", "员工");

  private static final List<Group> ROLES = List.of(
      role("管理员", "系统管理员|管理员"),
      role("只读成员", "只读成员|只读"),
      role("可编辑成员", "可编辑成员|可编辑"),
      role("所有成员", "所有成员|全体成员|全部成员"),
      role("创建者", "创建者|发起人|申请人"),
      role("评审人", "评审人员|评审人"),
      role("审批人", "审批人|审批者"),
      role("成员", "成员|团队成员"),
      role("用户", "用户"),
      role("访客", "访客"),
      role("审核员", "审核员"),
      role("负责人", "负责人"),
      role("医生", "医生"),
      role("患者", "患者"),
      role("学生", "学生"),
      role("教师", "教师"),
      role("商家", "商家"),
      role("居民", "居民"),
      role("员工", "员工"));

  private static final List<Group> ACTIONS = List.of(
      action("删除", "删除"),
      action("注销", "注销"),
      action("关闭", "关闭"),
      action("锁定", "锁定"),
      action("取消", "取消"),
      action("驳回", "驳回"),
      action("转交", "转交"),
      action("审批", "审批"),
      action("导出", "导出"),
      action("修改", "修改"),
      action("查看", "查看"),
      action("编辑", "(?<!可)编辑"),
      action("保存", "保存"),
      action("通知", "通知"),
      action("版本", "版本"),
      action("邀请", "邀请"),
      action("加入", "加入"),
      action("退出", "退出"),
      action("登录", "登录"),
      action("提交", "提交"),
      action("创建", "创建(?!者)"),
      action("审核", "审核"),
      action("拒绝", "拒绝"),
      action("二次确认", "二次确认|再次确认|二次核对|确认两次|确认环节|无需二次确认|无需确认|不需要二次确认|不需要确认|不用二次确认|不用确认|不必确认"),
      action("回滚", "回滚"),
      action("恢复", "恢复"),
      action("上传", "上传"),
      action("下载", "下载"),
      action("筛选", "筛选"),
      action("搜索", "搜索"),
      action("分页", "分页"),
      action("提示", "提示"));

  private static final List<Group> CONDITIONS = List.of(
      cond("不能", "不能|不得|禁止|不可|不允许|无法|拒绝"),
      cond("只能", "只能|只有|仅|唯一"),
      cond("无需确认", "无需|不需要|不用|不必"),
      cond("上限", "不超过|不超|不得超过|最多|上限|以内"),
      cond("下限", "不少于|至少|下限|不得少于|不低于"),
      cond("完成后", "完成后|结束后|结束时"),
      cond("退出后", "退出后|退出"),
      cond("失败时", "失败时|失败|异常时|异常"),
      cond("成功后", "成功后|成功时|成功"),
      cond("任意", "任意|所有文件格式|全部格式"),
      cond("二次确认", "二次确认|再次确认"));

  private static final Set<String> STRONG_CONDITIONS = Set.of("不能", "只能", "无需确认", "上限", "下限");
  /** “用户”是泛称，验收标准按场景写成访客、买家、卖家等时不应被误判为漏掉该角色。 */
  private static final Pattern GENERIC_USER = Pattern.compile("用户|访客|游客|会员|买家|卖家");

  private SourceFeatures() {}

  public record Feature(String label, String clause, List<Group> groups) {}

  private static Group role(String name, String regex) {
    return new Group("role", name, Pattern.compile(regex));
  }

  private static Group action(String name, String regex) {
    return new Group("action", name, Pattern.compile(regex));
  }

  private static Group cond(String name, String regex) {
    return new Group("cond", name, Pattern.compile(regex));
  }

  public static List<Feature> extract(String input) {
    if (input == null || input.isBlank()) return List.of();
    boolean roleConflict = ROLE_READONLY.matcher(input).find() && ROLE_ALL.matcher(input).find();
    List<Feature> features = new ArrayList<>();
    Set<String> seen = new LinkedHashSet<>();
    String scanInput = SourceConstraints.stripSectionNumbers(input);
    for (String raw : scanInput.split("[。；;\\n！？!?]")) {
      String clause = raw.trim();
      if (clause.length() < 6) continue;
      if (NUM_UNIT.matcher(clause).find()) continue; // 数字+单位交给 SourceConstraints
      if (roleConflict && (clause.contains("只读") || clause.contains("所有成员")) && clause.contains("修改")) continue;
      List<Group> matched = new ArrayList<>();
      boolean hasSpecificRole = false;
      for (Group group : ROLES) {
        if (group.pattern().matcher(clause).find()) {
          matched.add(group);
          if (SPECIFIC_ROLES.contains(group.name())) hasSpecificRole = true;
        }
      }
      if (hasSpecificRole) matched.removeIf(group -> "role".equals(group.kind()) && "成员".equals(group.name()));
      boolean hasAction = false;
      for (Group group : ACTIONS) {
        if (group.pattern().matcher(clause).find()) {
          matched.add(group);
          hasAction = true;
        }
      }
      List<Group> conditions = new ArrayList<>();
      boolean hasStrongCondition = false;
      for (Group group : CONDITIONS) {
        if (group.pattern().matcher(clause).find()) {
          conditions.add(group);
          matched.add(group);
          if (STRONG_CONDITIONS.contains(group.name())) hasStrongCondition = true;
        }
      }
      boolean hasRole = matched.stream().anyMatch(group -> "role".equals(group.kind()));
      if (!hasAction || (!hasRole && !hasStrongCondition)) continue;
      if (matched.isEmpty() || !seen.add(clause)) continue;
      String label = matched.stream().map(Group::name).reduce((a, b) -> a + "·" + b).orElse("功能约束");
      features.add(new Feature(label, clause, List.copyOf(matched)));
    }
    return List.copyOf(features);
  }

  /** 给模型看的关键功能来源句清单；没有可提取项时返回空串。 */
  public static String promptBlock(String input) {
    List<Feature> features = extract(input);
    if (features.isEmpty()) return "";
    StringBuilder builder = new StringBuilder();
    builder.append("\n\n关键功能来源句清单（程序从原文提取；必须逐条覆盖到某条验收标准的 then 或测试样例 expected，")
        .append("不得遗漏权限、删除/注销等破坏性操作、角色限定、通知/导出/关闭等整项功能）：\n");
    for (int i = 0; i < features.size(); i++) {
      Feature feature = features.get(i);
      builder.append(i + 1).append(". [").append(feature.label()).append("] ")
          .append(feature.clause()).append('\n');
    }
    builder.append("如果清单较长，请按流程或模块合并到 1-6 条验收标准中；合并后每个功能点仍必须能在某条标准或样例中逐项找到，")
        .append("不得因为合并而整项删除。\n");
    return builder.toString();
  }

  /** 逐条检查功能覆盖；同一功能的所有关键词组必须出现在同一条验收标准或样例 expected 中。 */
  public static List<ConstraintCheck> check(String input, Report report) {
    List<Feature> features = extract(input);
    if (features.isEmpty()) return List.of();
    List<Criterion> criteria = report.acceptanceCriteria() == null ? List.of() : report.acceptanceCriteria();
    List<TestSample> samples = report.testSamples() == null ? List.of() : report.testSamples();
    List<ConstraintCheck> rows = new ArrayList<>();
    for (Feature feature : features) {
      String coveredBy = null;
      for (Criterion criterion : criteria) {
        String haystack = criterion.title() + criterion.given() + criterion.when() + criterion.then();
        if (covers(feature, haystack)) {
          coveredBy = criterion.id();
          break;
        }
      }
      if (coveredBy == null) {
        for (TestSample sample : samples) {
          if (covers(feature, sample.expected())) {
            coveredBy = sample.id();
            break;
          }
        }
      }
      // 范围句可能列举六七个模块关键词，硬塞进一条 then 会逼 model 写近义词/漏词。
      // 对短语组较多的句子退一步：所有标准+样例合起来能找齐全部关键词组也算覆盖。
      if (coveredBy == null && feature.groups().size() >= 5) {
        StringBuilder wholeReport = new StringBuilder();
        for (Criterion criterion : criteria) {
          wholeReport.append(criterion.title()).append(criterion.given())
              .append(criterion.when()).append(criterion.then());
        }
        for (TestSample sample : samples) {
          wholeReport.append(sample.expected());
        }
        if (covers(feature, wholeReport.toString())) coveredBy = "多条合并";
      }
      rows.add(new ConstraintCheck(feature.label(), feature.clause(), coveredBy != null, coveredBy));
    }
    return rows;
  }

  private static boolean covers(Feature feature, String haystack) {
    if (haystack == null || haystack.isBlank()) return false;
    for (Group group : feature.groups()) {
      if ("role".equals(group.kind()) && "用户".equals(group.name())) {
        if (!GENERIC_USER.matcher(haystack).find()) return false;
        continue;
      }
      if (!group.pattern().matcher(haystack).find()) return false;
    }
    return true;
  }
}
