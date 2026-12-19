package com.example.ambiguity.agent.model;

import java.util.List;
import java.util.Map;

/**
 * 模型通道抽象。生产实现调用 OpenAI 兼容接口（默认 DeepSeek），
 * 测试用桩实现模拟 tool_calls 与错误，便于离线验证流程。
 */
public interface AgentModelClient {
  ChatResult complete(List<Map<String, Object>> messages, List<Map<String, Object>> tools);

  /**
   * 带单次等待上限的重载：Harness 传入“本步骤超时”与“总预算剩余”的较小值。
   * 默认实现忽略上限，保持既有桩实现的兼容性。
   */
  default ChatResult complete(List<Map<String, Object>> messages, List<Map<String, Object>> tools, int timeoutMs) {
    return complete(messages, tools);
  }

  /** 实际模型标识，用于运行日志与响应追溯；不包含密钥或认证头。 */
  default String modelId() {
    return "unknown";
  }

  record ChatResult(Map<String, Object> message, int promptTokens, int completionTokens) {
  }
}
