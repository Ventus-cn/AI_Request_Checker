package com.example.ambiguity.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按客户端与接口分桶的滑动窗口限流。
 * 计数发生在进入控制器之前，因此非法请求同样计入，避免用错误请求绕过限额。
 */
@Component
public class RateLimiter {
  public record Decision(boolean allowed, int limit, int remaining, long retryAfterSeconds) {}

  @Value("${app.security.enabled:true}")
  private boolean enabled = true;

  @Value("${app.security.rate-window-ms:60000}")
  private long windowMs = 60_000;

  @Value("${app.security.reviews-per-window:30}")
  private int reviewsLimit = 30;

  @Value("${app.security.acceptance-per-window:10}")
  private int acceptanceLimit = 10;

  @Value("${app.security.agent-per-window:20}")
  private int agentLimit = 20;

  private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

  /** 返回接口分桶名；不属于受限额接口时返回 null。 */
  public String bucketOf(String path) {
    if (path == null) return null;
    if (path.startsWith("/api/reviews")) return "reviews";
    if (path.startsWith("/api/acceptance")) return "acceptance";
    if (path.startsWith("/api/agent")) return "agent";
    return null;
  }

  public int limitOf(String bucket) {
    if (bucket == null) return 0;
    return switch (bucket) {
      case "reviews" -> reviewsLimit;
      case "acceptance" -> acceptanceLimit;
      case "agent" -> agentLimit;
      default -> 0;
    };
  }

  public Decision check(String bucket, String client) {
    int limit = limitOf(bucket);
    if (!enabled || bucket == null || limit <= 0) {
      return new Decision(true, limit, limit, 0);
    }
    long now = System.currentTimeMillis();
    String key = bucket + "|" + (client == null ? "unknown" : client);
    Deque<Long> hits = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
    pruneIfNeeded(now);
    synchronized (hits) {
      while (!hits.isEmpty() && now - hits.peekFirst() >= windowMs) {
        hits.pollFirst();
      }
      if (hits.size() >= limit) {
        long waitMs = windowMs - (now - hits.peekFirst());
        long seconds = Math.max(1, waitMs / 1000 + 1);
        return new Decision(false, limit, 0, seconds);
      }
      hits.addLast(now);
      return new Decision(true, limit, limit - hits.size(), 0);
    }
  }

  public long windowSeconds() {
    return Math.max(1, windowMs / 1000);
  }

  /** 清理过期分桶，避免长期运行时 Map 无限增长；只在阈值以上触发。 */
  private void pruneIfNeeded(long now) {
    if (windows.size() < 2_000) return;
    windows.entrySet().removeIf(entry -> {
      Deque<Long> hits = entry.getValue();
      synchronized (hits) {
        while (!hits.isEmpty() && now - hits.peekFirst() >= windowMs) {
          hits.pollFirst();
        }
        return hits.isEmpty();
      }
    });
  }

  /** 仅测试使用：清空所有窗口。 */
  public void reset() {
    windows.clear();
  }
}
