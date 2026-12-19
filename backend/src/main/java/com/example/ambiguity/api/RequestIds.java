package com.example.ambiguity.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 请求编号：每个请求一个，写进响应头、错误体和日志，便于用户报错时对齐服务端记录。 */
public final class RequestIds {
  public static final String ATTRIBUTE = "requestId";
  public static final String HEADER = "X-Request-Id";

  private RequestIds() {}

  /** 当前请求的编号；不在请求线程里时现场生成一个。 */
  public static String current() {
    if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
      HttpServletRequest request = attributes.getRequest();
      Object existing = request.getAttribute(ATTRIBUTE);
      if (existing instanceof String value && !value.isBlank()) return value;
    }
    return generate();
  }

  public static String generate() {
    return java.util.UUID.randomUUID().toString().substring(0, 8);
  }
}
