package com.example.ambiguity.agent;

import com.example.ambiguity.agent.dto.AgentDtos.StepView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一次 Agent 运行的状态：上下文消息、步数、预算、已执行的工具轨迹。
 * 确认挂起时该对象会被暂存，用户同意后从断点继续。
 */
public class AgentRun {
  public final String taskId;
  public final String question;
  public final List<Map<String, Object>> messages = new ArrayList<>();
  public final List<StepView> steps = new ArrayList<>();
  /** search_knowledge 真实返回的片段编号，回答只能引用这个集合内的编号。 */
  public final Set<String> knowledgeIds = new LinkedHashSet<>();
  public final long startedAt = System.currentTimeMillis();
  public long deadline;
  public int step;
  public int answerRetries;
  public int toolCallsThisStep;
  public int promptTokens;
  public int completionTokens;
  public int modelCalls;
  public Map<String, Object> lastStats;
  public int lastKnowledgeCount;
  public boolean deleteExecuted;
  /** 问题本身是统计类（数量/分布/占比），必须先有 compute_risk_stats 证据。 */
  public boolean statsIntent;
  /** 用户要查看某份档案的全部问题，必须用 get_review_detail 分页读全。 */
  public boolean issueListIntent;
  /** 用户还要求为每个问题给出整改/解决建议。 */
  public boolean issueAdviceIntent;
  /** 最近一次读取的问题清单所属档案与已读取的 issue id（跨页去重）。 */
  public String issueReviewId;
  public Integer issueTotal;
  public Integer issueNextPage;
  public final Set<String> issueIds = new LinkedHashSet<>();
  public String pendingTool;
  public String pendingArgs;

  public AgentRun(String taskId, String question, long deadline) {
    this.taskId = taskId;
    this.question = question;
    this.deadline = deadline;
  }

  public void addMessage(String role, String content) {
    Map<String, Object> message = new LinkedHashMap<>();
    message.put("role", role);
    message.put("content", content);
    messages.add(message);
  }

  public boolean expired() {
    return System.currentTimeMillis() > deadline;
  }

  /** 剩余运行预算（毫秒），用于取“本步骤超时”和“总时限剩余”的较小值。 */
  public long remainingMs() {
    return deadline - System.currentTimeMillis();
  }
}
