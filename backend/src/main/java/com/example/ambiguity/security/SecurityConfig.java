package com.example.ambiguity.security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 注册限流拦截器；只作用于 /api/**，静态资源与页面不受影响。 */
@Configuration
public class SecurityConfig implements WebMvcConfigurer {
  private final RateLimitInterceptor interceptor;

  public SecurityConfig(RateLimitInterceptor interceptor) {
    this.interceptor = interceptor;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(interceptor).addPathPatterns("/api/**");
  }
}
