package com.example.ambiguity.integration;

import com.example.ambiguity.integration.TaskDtos.ApplyResponse;
import com.example.ambiguity.integration.TaskDtos.EditRequest;
import com.example.ambiguity.integration.TaskDtos.SubmitRequest;
import com.example.ambiguity.integration.TaskDtos.TaskView;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 集成层任务接口。所有响应使用 TaskView；错误统一为 {code,error,status,retryable,actions}，
 * 界面据此决定显示哪条提示、给出哪些按钮，而不是各自拼字符串。
 */
@RestController
@RequestMapping("/api/acceptance/tasks")
public class AcceptanceTaskController {
  private final AcceptanceTaskService service;

  public AcceptanceTaskController(AcceptanceTaskService service) {
    this.service = service;
  }

  @PostMapping
  public ResponseEntity<TaskView> submit(@RequestBody SubmitRequest request) {
    TaskView view = service.submit(request);
    return ResponseEntity.status(view.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(view);
  }

  @GetMapping("/{taskId}")
  public TaskView get(@PathVariable String taskId) {
    return service.get(taskId);
  }

  @GetMapping
  public List<TaskView> list(@RequestParam("reviewId") String reviewId) {
    return service.listByReview(reviewId);
  }

  @PostMapping("/{taskId}/cancel")
  public ResponseEntity<TaskView> cancel(@PathVariable String taskId) {
    return ResponseEntity.accepted().body(service.cancel(taskId));
  }

  @PostMapping("/{taskId}/retry")
  public ResponseEntity<TaskView> retry(@PathVariable String taskId) {
    return ResponseEntity.accepted().body(service.retry(taskId));
  }

  @PostMapping("/{taskId}/fallback")
  public TaskView fallback(@PathVariable String taskId) {
    return service.fallback(taskId);
  }

  @PostMapping("/{taskId}/handoff")
  public ResponseEntity<TaskView> handoff(@PathVariable String taskId) {
    return ResponseEntity.status(HttpStatus.CREATED).body(service.handoff(taskId));
  }

  @PutMapping("/{taskId}/result")
  public TaskView edit(@PathVariable String taskId, @RequestBody EditRequest request) {
    return service.edit(taskId, request);
  }

  @PostMapping("/{taskId}/apply")
  public ApplyResponse apply(@PathVariable String taskId) {
    return service.apply(taskId);
  }

  @PostMapping("/{taskId}/discard")
  public TaskView discard(@PathVariable String taskId) {
    return service.discard(taskId);
  }

}
