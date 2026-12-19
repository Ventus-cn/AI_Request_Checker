package com.example.ambiguity.acceptance.model;

import com.example.ambiguity.acceptance.AcceptanceProperties;
import com.example.ambiguity.ai.ChatCompletions;
import com.example.ambiguity.ai.ModelCallException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/** OpenAI 兼容 chat/completions 通道。超时、温度、Token 上限全部来自 AcceptanceProperties。 */
@Component
public class AcceptanceModelClient {
  private final ObjectMapper mapper = new ObjectMapper();
  private final RestClient client;
  private final AcceptanceProperties props;

  @Value("${app.qwen-api-key:}") private String apiKey;
  @Value("${app.qwen-url:https://maas.qianwenaiapi.com/compatible-mode/v1/chat/completions}") private String url;
  @Value("${app.ai-thinking:false}") private boolean thinking;

  public AcceptanceModelClient(AcceptanceProperties props) {
    this.props = props;
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(10_000);
    factory.setReadTimeout((int) Math.min(props.getTimeoutMs(), 300_000));
    this.client = RestClient.builder().requestFactory(factory).build();
  }

  public ChatResult chat(String system, String user) {
    return chat(List.of(
        Map.of("role", "system", "content", system),
        Map.of("role", "user", "content", user)));
  }

  public ChatResult chat(List<Map<String, String>> messages) {
    if (apiKey == null || apiKey.isBlank()) throw new IllegalStateException("未配置 API Key（AI_API_KEY 或 DASHSCOPE_API_KEY），无法调用模型");
    Map<String, Object> payload = ChatCompletions.payload(props.getModel(), props.getTemperature(),
        props.getMaxTokens(), messages, thinking);
    long started = System.currentTimeMillis();
    try {
      String body = client.post().uri(url)
          .header("Authorization", "Bearer " + apiKey)
          .contentType(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .body(String.class);
      JsonNode root = mapper.readTree(body);
      JsonNode message = root.path("choices").path(0).path("message");
      String content = message.path("content").asText("");
      if (content == null || content.isBlank()) {
        String finish = root.path("choices").path(0).path("finish_reason").asText("");
        throw new ModelCallException("模型返回空正文" + ("length".equals(finish)
            ? "（finish_reason=length，思考链占满了 max_tokens，请关闭 AI_THINKING 或提高 ACCEPTANCE_MAX_TOKENS）" : ""));
      }
      JsonNode usage = root.path("usage");
      return new ChatResult(
          content,
          usage.path("prompt_tokens").asInt(0),
          usage.path("completion_tokens").asInt(0),
          System.currentTimeMillis() - started);
    } catch (ModelCallException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalStateException("模型调用失败：" + rootMessage(e), e);
    }
  }

  private String rootMessage(Exception e) {
    String message = e.getMessage();
    if (message == null || message.isBlank()) return e.getClass().getSimpleName();
    return message.length() > 300 ? message.substring(0, 300) : message;
  }

  public record ChatResult(String content, int promptTokens, int completionTokens, long durationMs) {}
}
