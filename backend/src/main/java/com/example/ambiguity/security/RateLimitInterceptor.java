package com.example.ambiguity.security;

import com.example.ambiguity.api.RequestIds;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 在进入控制器前做接口限流；超限返回 429 与可读提示，并记安全审计。 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {
  private final RateLimiter limiter;
  private final SecurityAuditLogger audit;
  private final ObjectMapper mapper = new ObjectMapper();

  public RateLimitInterceptor(RateLimiter limiter, SecurityAuditLogger audit) {
    this.limiter = limiter;
    this.audit = audit;
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
    if (!"POST".equalsIgnoreCase(request.getMethod())) return true;
    String path = request.getRequestURI();
    String bucket = limiter.bucketOf(path);
    if (bucket == null) return true;

    RateLimiter.Decision decision = limiter.check(bucket, clientOf(request));
    if (decision.allowed()) {
      response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
      response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
      return true;
    }

    audit.event("RATE_LIMITED", Map.of(
        "bucket", bucket, "path", path, "limit", decision.limit(),
        "windowSeconds", limiter.windowSeconds(), "client", clientOf(request)));
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", "RATE_LIMITED");
    body.put("error", "请求过于频繁：每 " + limiter.windowSeconds() + " 秒最多 " + decision.limit()
        + " 次，请稍后重试。");
    body.put("requestId", RequestIds.current());
    body.put("retryable", true);
    body.put("actions", List.of("稍后重试"));
    body.put("rateLimit", Map.of("limit", decision.limit(),
        "windowSeconds", limiter.windowSeconds(), "retryAfterSeconds", decision.retryAfterSeconds()));
    response.setStatus(429);
    response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
    response.setContentType("application/json;charset=UTF-8");
    response.getWriter().write(mapper.writeValueAsString(body));
    return false;
  }

  private String clientOf(HttpServletRequest request) {
    String forwarded = request.getHeader("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      return forwarded.split(",")[0].trim();
    }
    return request.getRemoteAddr();
  }
}
