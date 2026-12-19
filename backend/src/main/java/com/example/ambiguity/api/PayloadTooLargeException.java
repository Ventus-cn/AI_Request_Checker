package com.example.ambiguity.api;

/** 上传体积超过业务上限：HTTP 413，而不是笼统的 400。 */
public class PayloadTooLargeException extends RuntimeException {
  private final long limitBytes;

  public PayloadTooLargeException(String message, long limitBytes) {
    super(message);
    this.limitBytes = limitBytes;
  }

  public long getLimitBytes() {
    return limitBytes;
  }
}
