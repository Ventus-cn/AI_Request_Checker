package com.example.ambiguity.api;

import com.example.ambiguity.ai.ModelCallException;
import com.example.ambiguity.integration.ApiException;
import com.example.ambiguity.security.ReportValidator;
import com.example.ambiguity.security.SensitiveDataMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * 统一错误出口：参数 400、超限 413、不存在 404、并发冲突 409、
 * 持久化失败 500、外部模型失败 502。
 *
 * 响应固定为 {code,error,requestId,retryable,actions}：
 * 客户端按 code 判断，用户读到可理解的消息；堆栈、密钥、模型原始正文、
 * 数据库地址与本机路径只进服务端日志，并且先脱敏。
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(PayloadTooLargeException.class)
  public ResponseEntity<Map<String, Object>> tooLarge(PayloadTooLargeException e) {
    return error(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", e.getMessage(), false,
        List.of("压缩或拆分文件后重试"));
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ResponseEntity<Map<String, Object>> multipartTooLarge(MaxUploadSizeExceededException e) {
    log.warn("upload_rejected requestId={} reason=max-upload-size", RequestIds.current());
    return error(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE",
        "上传内容超过服务端限制，请压缩或拆分后重试", false, List.of("压缩或拆分文件后重试"));
  }

  /** 请求体不是合法 JSON、字段类型不符：属于参数错误，不应落入 500。 */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException e) {
    return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "请求体不是合法的 JSON 或字段类型不正确", false,
        List.of("检查请求体后重试"));
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<Map<String, Object>> typeMismatch(MethodArgumentTypeMismatchException e) {
    return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
        "参数 " + e.getName() + " 格式不正确", false, List.of("检查参数格式后重试"));
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<Map<String, Object>> missingParameter(MissingServletRequestParameterException e) {
    return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
        "缺少必需参数：" + e.getParameterName(), false, List.of("补充参数后重试"));
  }

  @ExceptionHandler(MissingServletRequestPartException.class)
  public ResponseEntity<Map<String, Object>> missingPart(MissingServletRequestPartException e) {
    return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
        "缺少上传文件或表单字段：" + e.getRequestPartName(), false, List.of("重新选择文件后上传"));
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<Map<String, Object>> methodNotAllowed(HttpRequestMethodNotSupportedException e) {
    return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
        "该接口不支持 " + e.getMethod() + " 方法", false, List.of("检查请求方法"));
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  public ResponseEntity<Map<String, Object>> mediaType(HttpMediaTypeNotSupportedException e) {
    return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
        "请求的 Content-Type 不受支持", false, List.of("使用 application/json 或 multipart/form-data"));
  }

  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<Map<String, Object>> noResource(NoResourceFoundException e) {
    return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "接口或资源不存在", false,
        List.of("检查请求路径"));
  }

  @ExceptionHandler(NoSuchElementException.class)
  public ResponseEntity<Map<String, Object>> notFound(NoSuchElementException e) {
    String message = e.getMessage() == null ? "请求的资源不存在" : e.getMessage();
    return error(HttpStatus.NOT_FOUND, "NOT_FOUND", message, false, List.of("返回列表后重试"));
  }

  @ExceptionHandler(OptimisticLockingFailureException.class)
  public ResponseEntity<Map<String, Object>> conflict(OptimisticLockingFailureException e) {
    log.warn("optimistic_lock requestId={}", RequestIds.current());
    return error(HttpStatus.CONFLICT, "CONFLICT", "该档案刚刚被另一位请求更新，请刷新后重试", true,
        List.of("刷新档案", "重新提交本次修改"));
  }

  @ExceptionHandler(ModelCallException.class)
  public ResponseEntity<Map<String, Object>> modelFailure(ModelCallException e) {
    log.warn("model_failure requestId={} retryable={} message={}",
        RequestIds.current(), e.isRetryable(), SensitiveDataMasker.maskText(e.getMessage()));
    return error(HttpStatus.BAD_GATEWAY, "MODEL_UNAVAILABLE", e.getMessage(), e.isRetryable(),
        List.of("稍后重试", "改用 Mock 演示模式", "检查模型通道与额度"));
  }

  @ExceptionHandler(ReportValidator.InvalidReportException.class)
  public ResponseEntity<Map<String, Object>> invalidOutput(ReportValidator.InvalidReportException e) {
    log.warn("output_invalid requestId={} message={}", RequestIds.current(),
        SensitiveDataMasker.maskText(e.getMessage()));
    return error(HttpStatus.BAD_GATEWAY, "OUTPUT_INVALID", e.getMessage(), true,
        List.of("重试本次审查", "换用 Prompt 版本后重试"));
  }

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<Map<String, Object>> apiException(ApiException e) {
    Map<String, Object> body = body(e.getCode(), e.getMessage(), e.isRetryable(), e.getActions());
    return ResponseEntity.status(e.getStatus()).contentType(MediaType.APPLICATION_JSON).body(body);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException e) {
    return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
        e.getMessage() == null ? "请求参数不合法" : e.getMessage(), false, List.of("检查输入后重试"));
  }

  @ExceptionHandler(DataAccessException.class)
  public ResponseEntity<Map<String, Object>> persistence(DataAccessException e) {
    log.error("persistence_failure requestId={} type={}", RequestIds.current(), e.getClass().getName(), e);
    return error(HttpStatus.INTERNAL_SERVER_ERROR, "PERSISTENCE_ERROR", "保存数据失败，本次修改未生效，请重试",
        true, List.of("稍后重试"));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<Map<String, Object>> unexpected(Exception e) {
    String id = RequestIds.current();
    String masked = SensitiveDataMasker.maskText(String.valueOf(e.getMessage()));
    log.error("unhandled_error requestId={} type={} message={}", id, e.getClass().getName(), masked, e);
    return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
        "服务内部错误，本次操作未完成（请求编号 " + id + "）", true,
        List.of("稍后重试", "把请求编号反馈给维护者"));
  }

  private ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message,
                                                    boolean retryable, List<String> actions) {
    return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
        .body(body(code, message, retryable, actions));
  }

  private Map<String, Object> body(String code, String message, boolean retryable, List<String> actions) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("code", code);
    body.put("error", message == null || message.isBlank()
        ? "请求处理失败" : SensitiveDataMasker.maskText(message));
    body.put("requestId", RequestIds.current());
    body.put("retryable", retryable);
    body.put("actions", actions == null ? List.of() : actions);
    return body;
  }
}
