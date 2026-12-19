package com.example.ambiguity.agent;

import com.example.ambiguity.agent.dto.AgentDtos.*;
import org.springframework.web.bind.annotation.*;

/**
 * 档案分析 Agent 的 REST 入口。
 * 错误响应由 GlobalExceptionHandler 统一输出 {code,error,requestId,retryable,actions}，
 * 不暴露 API Key、模型原始正文、堆栈或本机路径。
 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {
  private final AgentService service;

  public AgentController(AgentService service) {
    this.service = service;
  }

  @PostMapping("/runs")
  public RunResponse run(@RequestBody(required = false) RunRequest request) {
    if (request == null || request.question() == null || request.question().isBlank()) {
      throw new IllegalArgumentException("问题不能为空");
    }
    String question = request.question().trim();
    if (question.length() > 500) {
      throw new IllegalArgumentException("问题不能超过 500 个字符");
    }
    return service.start(question);
  }

  @PostMapping("/runs/{taskId}/confirm")
  public RunResponse confirm(@PathVariable String taskId,
                             @RequestBody(required = false) ConfirmRequest request) {
    if (request == null || request.approved() == null) {
      throw new IllegalArgumentException("缺少 approved 字段");
    }
    return service.confirm(taskId, request.approved());
  }

}
