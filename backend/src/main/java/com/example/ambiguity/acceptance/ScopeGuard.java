package com.example.ambiguity.acceptance;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * 范围预检：只拦截“让 AI 直接办事”的明显非软件请求，避免把采购、付款、医疗等业务领域的软件需求误拒。
 * 真正的软件/非软件判断仍交给模型按 Prompt 完成；本类只做保守的明显场景拦截。
 */
@Component
public class ScopeGuard {
  private static final Pattern SOFTWARE_CUES = Pattern.compile(
      "(系统|软件|平台|页面|功能|模块|用户|角色|权限|接口|字段|数据库|流程|客户端|APP|后台|需求|验收|"
          + "登录|上传|导出|通知|报表|订单|申请单|工作流)");

  private static final Pattern DIRECT_NON_SOFTWARE = Pattern.compile(
      "(帮我|请|直接|替我)?(采购|报价|推荐|给出|制定|诊断|诉讼|菜谱|旅游|股票|基金|付款|审批)");

  public boolean shouldRefuse(String text) {
    if (text == null || text.isBlank()) return false;
    boolean software = SOFTWARE_CUES.matcher(text).find();
    boolean direct = DIRECT_NON_SOFTWARE.matcher(text).find();
    return direct && !software;
  }
}
