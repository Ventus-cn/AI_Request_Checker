package com.example.ambiguity.controller;

import com.example.ambiguity.api.PayloadTooLargeException;
import com.example.ambiguity.dto.ReviewDtos.*;
import com.example.ambiguity.service.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

/**
 * 审查档案接口。错误不在本类拼接文案：参数 400、超限 413、不存在 404、
 * 模型失败 502、持久化失败 500 统一由 GlobalExceptionHandler 输出
 * {code,error,requestId,retryable,actions}。
 */
@RestController @RequestMapping("/api/reviews")
public class ReviewController {
  private static final long MAX_UPLOAD_BYTES = 50L * 1024 * 1024;
  private final ReviewService reviews; private final DocumentService docs; private final ReportPdfService pdf;
  public ReviewController(ReviewService reviews,DocumentService docs,ReportPdfService pdf){this.reviews=reviews;this.docs=docs;this.pdf=pdf;}
  @PostMapping public ReviewResponse create(@RequestBody ReviewRequest req){return reviews.create(req);}
  @PostMapping("/upload") public ParseResponse upload(@RequestParam("file") MultipartFile file) throws Exception {
    if (file == null || file.isEmpty()) throw new IllegalArgumentException("上传文件不能为空");
    if (file.getSize() > MAX_UPLOAD_BYTES) {
      throw new PayloadTooLargeException("文件不能超过 50 MB（当前 " + (file.getSize() / 1024 / 1024)
          + " MB），请压缩或拆分后重试", MAX_UPLOAD_BYTES);
    }
    return docs.extract(file);
  }
  @PostMapping("/{id}/follow-up") public ReviewResponse follow(@PathVariable UUID id,@RequestBody FollowUpRequest req){if(req==null||req.question()==null||req.question().isBlank())throw new IllegalArgumentException("追问内容不能为空");return reviews.follow(id,req.question());}
  @GetMapping public List<HistoryItem> history(){return reviews.history();}
  @GetMapping("/{id}") public ReviewResponse get(@PathVariable UUID id){return reviews.get(id);}
  @GetMapping("/{id}/acceptance") public Map<String,Object> acceptance(@PathVariable UUID id){return reviews.getAcceptance(id);}
  @GetMapping(value="/{id}/report.pdf", produces=MediaType.APPLICATION_PDF_VALUE)
  public ResponseEntity<byte[]> export(@PathVariable UUID id) throws Exception {
    byte[] bytes = pdf.export(reviews.get(id));
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("review-"+id+".pdf").build().toString())
        .cacheControl(CacheControl.noStore()).body(bytes);
  }
  @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable UUID id){reviews.delete(id);}
}
