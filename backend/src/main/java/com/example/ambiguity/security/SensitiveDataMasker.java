package com.example.ambiguity.security;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 敏感信息掩码：只用于日志与落盘产物，数据库中的原文不受影响，页面仍可回看。
 * 覆盖手机号、邮箱、身份证、银行卡、API Key 与 Bearer 凭据。
 */
public final class SensitiveDataMasker {
  public record Result(String text, int count) {}

  private record Rule(Pattern pattern, Function<Matcher, String> replacement) {}

  private static final List<Rule> RULES = List.of(
      new Rule(Pattern.compile("(?<!\\d)(\\d{6})(\\d{8})(\\d{3}[0-9Xx])(?!\\d)"),
          m -> m.group(1) + "********" + m.group(3)),
      new Rule(Pattern.compile("(?<!\\d)(\\d{4})(\\d{8,11})(\\d{4})(?!\\d)"),
          m -> m.group(1) + "****" + m.group(3)),
      new Rule(Pattern.compile("(?<!\\d)(1[3-9]\\d)(\\d{4})(\\d{4})(?!\\d)"),
          m -> m.group(1) + "****" + m.group(3)),
      new Rule(Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*(@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})"),
          m -> m.group(1) + "***" + m.group(2)),
      new Rule(Pattern.compile("(?i)(sk-)([A-Za-z0-9]{8,})"),
          m -> m.group(1) + "****" + m.group(2).substring(m.group(2).length() - 4)),
      new Rule(Pattern.compile("(?i)(bearer\\s+)([A-Za-z0-9._-]{8,})"),
          m -> m.group(1) + "****")
  );

  private SensitiveDataMasker() {}

  /** 返回掩码后的文本与命中次数。 */
  public static Result mask(String text) {
    if (text == null || text.isEmpty()) return new Result(text == null ? "" : text, 0);
    String current = text;
    int count = 0;
    for (Rule rule : RULES) {
      Matcher matcher = rule.pattern().matcher(current);
      StringBuilder builder = new StringBuilder();
      int last = 0;
      boolean hit = false;
      while (matcher.find()) {
        builder.append(current, last, matcher.start());
        builder.append(rule.replacement().apply(matcher));
        last = matcher.end();
        count++;
        hit = true;
      }
      if (hit) {
        builder.append(current.substring(last));
        current = builder.toString();
      }
    }
    return new Result(current, count);
  }

  public static String maskText(String text) {
    return mask(text).text();
  }
}
