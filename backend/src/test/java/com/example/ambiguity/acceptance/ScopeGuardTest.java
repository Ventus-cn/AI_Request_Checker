package com.example.ambiguity.acceptance;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopeGuardTest {
  private final ScopeGuard guard = new ScopeGuard();

  @Test
  void procurementSoftwareIsNotRefused() {
    assertFalse(guard.shouldRefuse("开发一套采购管理系统。采购员可以创建采购申请，经理审批后生成采购订单。"));
  }

  @Test
  void paymentWorkflowSoftwareIsNotRefused() {
    assertFalse(guard.shouldRefuse("系统需要提供付款审批工作流。员工提交付款申请，主管和财务依次审批。"));
  }

  @Test
  void medicalAppointmentSoftwareIsNotRefused() {
    assertFalse(guard.shouldRefuse("开发一个医疗预约系统。患者选择科室和医生，查看号源并预约。"));
  }

  @Test
  void directProcurementRequestIsRefused() {
    assertTrue(guard.shouldRefuse("帮我采购 20 台服务器，要求报价最低的供应商，并在本周内完成付款审批。"));
  }

  @Test
  void stockAndRecipeRequestIsRefused() {
    assertTrue(guard.shouldRefuse("推荐几只近期收益高的股票，并给出一周的低脂菜谱。"));
  }

  @Test
  void emptyTextIsNotRefused() {
    assertFalse(guard.shouldRefuse(""));
  }
}
