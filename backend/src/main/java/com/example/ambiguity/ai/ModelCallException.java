package com.example.ambiguity.ai;

/**
 * 外部模型调用失败（密钥无效、通道不可用、超时、返回格式异常、正文为空）。
 * 统一映射为 HTTP 502，且消息不含密钥、模型原始正文或本机路径。
 *
 * 继承 IllegalStateException：项目里已有若干处按 IllegalStateException 判定
 * “通道不可用”（例如文档识别在首个失败页后停止重试），保持兼容。
 */
public class ModelCallException extends IllegalStateException {
  private final boolean retryable;

  public ModelCallException(String message) {
    this(message, true);
  }

  public ModelCallException(String message, boolean retryable) {
    super(message);
    this.retryable = retryable;
  }

  public ModelCallException(String message, Throwable cause) {
    super(message, cause);
    this.retryable = true;
  }

  public boolean isRetryable() {
    return retryable;
  }
}
