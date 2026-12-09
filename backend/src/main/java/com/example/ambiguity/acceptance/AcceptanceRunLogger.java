package com.example.ambiguity.acceptance;

import com.example.ambiguity.security.SensitiveDataMasker;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** 逐事件写 JSONL（可追溯），另存一次运行的完整 JSON 产物（含原始输出与检查结果）。 */
@Component
public class AcceptanceRunLogger {
  private final ObjectMapper mapper = new ObjectMapper();

  @Value("${app.acceptance.log-dir:./logs/acceptance-runs}")
  private String logDir;

  public void event(String runId, int attempt, String phase, Map<String, Object> fields) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("runId", runId);
    row.put("ts", OffsetDateTime.now().toString());
    row.put("attempt", attempt);
    row.put("phase", phase);
    for (Map.Entry<String, Object> entry : fields.entrySet()) {
      Object value = entry.getValue();
      row.put(entry.getKey(), value instanceof String text ? SensitiveDataMasker.maskText(text) : value);
    }
    try {
      append(Path.of(logDir, runId + ".jsonl"), mapper.writeValueAsString(row) + System.lineSeparator());
    } catch (Exception ignored) {
      // 日志失败不影响主流程；运行结果仍通过接口返回。
    }
  }

  public void artifact(String runId, Map<String, Object> artifact) {
    try {
      Path dir = Path.of(logDir);
      Files.createDirectories(dir);
      // 整份产物统一脱敏：模型输出中可能复述原文里的手机号、邮箱等个人信息。
      String json = SensitiveDataMasker.maskText(
          mapper.writerWithDefaultPrettyPrinter().writeValueAsString(artifact));
      Files.writeString(dir.resolve(runId + ".json"), json,
          StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    } catch (Exception ignored) {
    }
  }

  private void append(Path file, String line) throws Exception {
    Files.createDirectories(file.getParent());
    Files.writeString(file, line, StandardCharsets.UTF_8,
        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
  }
}