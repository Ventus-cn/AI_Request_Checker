package com.example.ambiguity.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 等待人工确认的运行暂存区（单机原型，内存实现）。
 *
 * 语义约定：
 * - 确认令牌一次性消费：take() 先移除再校验，重复确认得到 404，不会执行第二次写操作；
 * - 确认窗口由 confirm-ttl-ms 控制，超时条目定时清理，避免内存里留下无法完成的任务；
 * - 确认窗口只限制“等待用户”，不占用运行预算；用户确认后由 Harness 重新给一段运行预算。
 */
@Component
public class AgentRunStore {
  private final Map<String, Pending> pending = new ConcurrentHashMap<>();
  @Value("${app.agent.confirm-ttl-ms:300000}")
  private long ttlMs;

  public record Pending(AgentRun run, String tool, String args, String callId, long createdAt) {
  }

  public void put(AgentRun run, String tool, String args, String callId) {
    pending.put(run.taskId, new Pending(run, tool, args, callId, System.currentTimeMillis()));
  }

  /** 一次性消费：先移除，再判断是否过期。 */
  public Pending take(String taskId) {
    Pending item = pending.remove(taskId);
    if (item == null) throw new NoSuchElementException("任务不存在或确认已过期，请重新发起分析");
    if (System.currentTimeMillis() - item.createdAt() > ttlMs) {
      throw new NoSuchElementException("确认已过期，请重新发起分析");
    }
    return item;
  }

  /** 定时清理过期待确认项：进程不重启也不会留下永远结束不了的任务。 */
  @Scheduled(fixedDelay = 60_000L)
  public void purgeExpired() {
    long now = System.currentTimeMillis();
    pending.entrySet().removeIf(entry -> now - entry.getValue().createdAt() > ttlMs);
  }

  /** 仅用于测试与诊断。 */
  public int size() {
    return pending.size();
  }
}
