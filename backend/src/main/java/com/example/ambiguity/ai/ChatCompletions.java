package com.example.ambiguity.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容 chat/completions 的报文组装与响应读取。
 *
 * 统一处理 deepseek-v4.1-flash 的两个特性：
 * 1. 默认开启思考链（reasoning_content），需要显式关闭才能在 content 里拿到答案，
 *    否则小 max_tokens 时 content 为空、finish_reason=length；
 * 2. 正文可能为空，调用方必须当成失败，不能把空字符串当成合法结果保存。
 */
public final class ChatCompletions {
  private ChatCompletions() {}

  public static Map<String, Object> payload(String model, double temperature, Integer maxTokens,
                                            List<?> messages, boolean thinking) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("model", model);
    payload.put("temperature", temperature);
    payload.put("messages", messages);
    if (maxTokens != null) payload.put("max_tokens", maxTokens);
    if (!thinking) payload.put("enable_thinking", false);
    return payload;
  }

  /** 取第一条 choice 的 assistant 消息（原始 Map，保留 tool_calls 等字段）。 */
  public static Map<String, Object> message(Map<?, ?> response) {
    if (response == null || !(response.get("choices") instanceof List<?> choices) || choices.isEmpty()) {
      throw new ModelCallException("模型未返回 choices，请稍后重试");
    }
    Object first = choices.get(0);
    if (!(first instanceof Map<?, ?> choice) || !(choice.get("message") instanceof Map<?, ?> message)) {
      throw new ModelCallException("模型返回缺少 message 字段");
    }
    Map<String, Object> normalized = new LinkedHashMap<>();
    message.forEach((key, value) -> normalized.put(String.valueOf(key), value));
    return normalized;
  }

  /** 取正文；为空时抛错，说明是否被截断，避免把空结果当成有效输出。 */
  public static String content(Map<?, ?> response) {
    Map<String, Object> message = message(response);
    Object value = message.get("content");
    String text = value == null ? "" : String.valueOf(value).trim();
    if (!text.isEmpty()) return text;
    String finish = finishReason(response);
    if ("length".equals(finish)) {
      throw new ModelCallException("模型输出被截断（finish_reason=length）：请关闭思考链或提高 max_tokens 后重试");
    }
    if (message.get("tool_calls") instanceof List<?> calls && !calls.isEmpty()) {
      throw new ModelCallException("模型只返回了工具调用，没有正文");
    }
    throw new ModelCallException("模型返回空正文，请稍后重试");
  }

  public static String finishReason(Map<?, ?> response) {
    if (response == null || !(response.get("choices") instanceof List<?> choices) || choices.isEmpty()) return "";
    Object first = choices.get(0);
    if (!(first instanceof Map<?, ?> choice)) return "";
    Object reason = choice.get("finish_reason");
    return reason == null ? "" : String.valueOf(reason);
  }

  public static int asInt(Object value) {
    return value instanceof Number number ? number.intValue() : 0;
  }

  public static Map<?, ?> usage(Map<?, ?> response) {
    return response != null && response.get("usage") instanceof Map<?, ?> usage ? usage : Map.of();
  }
}
