package com.example.ambiguity.security;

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

/**
 * 安全审计日志：注入命中、输出校验失败、限流触发等事件逐行落盘。
 * 字段先经脱敏；写入失败不影响主流程。
 */
@Component
public class SecurityAuditLogger {
  private final ObjectMapper mapper = new ObjectMapper();

  @Value("${app.security.log-dir:./logs/security}")
  private String directory;

  public void event(String type, Map<String, Object> fields) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("ts", OffsetDateTime.now().toString());
    row.put("type", type);
    if (fields != null) {
      for (Map.Entry<String, Object> entry : fields.entrySet()) {
        Object value = entry.getValue();
        row.put(entry.getKey(), value instanceof String text ? SensitiveDataMasker.maskText(text) : value);
      }
    }
    try {
      Path dir = Path.of(directory);
      Files.createDirectories(dir);
      synchronized (this) {
        Files.writeString(dir.resolve("security.jsonl"),
            mapper.writeValueAsString(row) + System.lineSeparator(),
            StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      }
    } catch (Exception ignored) {
      // 审计失败不阻断业务；事件同时出现在应用日志中。
    }
  }
}
