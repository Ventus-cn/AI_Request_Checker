package com.example.ambiguity.service;

import com.example.ambiguity.dto.ReviewDtos.*;
import com.example.ambiguity.model.Review;
import com.example.ambiguity.repository.ReviewRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class ReviewService {
  private static final Logger log = LoggerFactory.getLogger(ReviewService.class);
  private final ReviewRepository repo; private final AiReviewService ai; private final ObjectMapper mapper = new ObjectMapper();
  public ReviewService(ReviewRepository repo, AiReviewService ai){this.repo=repo;this.ai=ai;}
  private static final Set<String> MODES = Set.of("全面审查", "可测试性", "安全与权限");
  /**
   * 档案级一致性控制：追问保存、删除和验收标准保存共用同一组分段锁。
   *
   * - 固定 64 个锁对象（按档案编号哈希取模），不再是随档案数量增长的 Map，
   *   不存在“删除时移除正被线程持有的锁”导致同一档案出现两把锁的问题；
   * - 追问的模型调用在锁外进行，只有“重新读取 → 追加版本 → 保存”在锁内；
   * - 删除同样在锁内执行，因此不会出现追问读到实体、删除先完成、追问再把旧实体写回的情况。
   *   追问在锁内重新读取档案，已删除时直接返回 404，档案不会复活。
   * - 不同档案可能落到同一分段锁上，只会在保存阶段短暂串行，不影响正确性。
   */
  private static final int LOCK_STRIPES = 64;
  private final Object[] archiveLocks = createLocks();

  /** 测试钩子：追问已进入档案锁并完成重读、保存之前调用，默认空操作。 */
  volatile Consumer<UUID> beforeFollowSave = id -> {};
  /** 测试钩子：删除已进入档案锁、真正删除之前调用，默认空操作。 */
  volatile Consumer<UUID> beforeDelete = id -> {};

  private static Object[] createLocks() {
    Object[] locks = new Object[LOCK_STRIPES];
    for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    return locks;
  }

  private Object lockFor(UUID id) {
    return archiveLocks[Math.floorMod(id.hashCode(), archiveLocks.length)];
  }

  public ReviewResponse create(ReviewRequest req){
    if (req == null || req.text() == null || req.text().isBlank()) throw new IllegalArgumentException("需求文本不能为空");
    if (req.text().length() > 100000) throw new IllegalArgumentException("需求文本不能超过 100000 个字符");
    String mode=req.mode()==null||req.mode().isBlank()?"全面审查":req.mode();
    if (!MODES.contains(mode)) throw new IllegalArgumentException("不支持的审查模式");
    String promptVersion = normalizePromptVersion(req.promptVersion());
    log.info("review.create mode={} promptVersion={} chars={}", mode, promptVersion, req.text().length());
    Map<String,Object> report=ai.review(req.text(),mode,promptVersion);
    if(req.document()!=null) report.put("document", mapper.convertValue(req.document(), Map.class));
    report.put("generatedAt", Instant.now().toString());
    return save(req.text(),mode,report);
  }

  private ReviewResponse save(String text,String mode,Map<String,Object> report){
    try {
      Review r=new Review(text,mode,mapper.writeValueAsString(report));
      Review saved=repo.save(r);
      log.info("review.saved id={}", saved.getId());
      return response(saved);
    } catch(Exception e){
      log.error("review.save_failed",e);
      throw new IllegalStateException("保存审查记录失败");
    }
  }

  /**
   * 追问：模型只拿到「原文 / 当前报告 / 追问」三个独立字段，
   * quote 仅与档案原文核验；旧版本连同生成时间一起进 versions，页面可回看。
   */
  public ReviewResponse follow(UUID id,String q){
    if (q == null || q.isBlank()) throw new IllegalArgumentException("追问内容不能为空");
    if (q.length() > 2000) throw new IllegalArgumentException("追问不能超过 2000 个字符");
    Review snapshot=repo.findById(id).orElseThrow(()->new NoSuchElementException("审查记录不存在"));
    Map<String,Object> previous = readReport(snapshot.getReportJson());
    String promptVersion = normalizePromptVersion(String.valueOf(previous.getOrDefault("promptVersion", "revised")));
    // 模型调用放在锁外：慢调用不阻塞同一档案的其他读请求。
    Map<String,Object> report=ai.followUp(snapshot.getText(), q, previous, snapshot.getMode(), promptVersion);
    if(previous.containsKey("document")) report.put("document",previous.get("document"));
    report.put("generatedAt", Instant.now().toString());
    synchronized (lockFor(id)) {
      try {
        // 锁内重新读取，保证两个并发追问都能看到对方的版本。
        Review fresh=repo.findById(id).orElseThrow(()->new NoSuchElementException("审查记录不存在"));
        List<Map<String,Object>> versions=mapper.readValue(fresh.getVersionsJson(),new TypeReference<>(){});
        versions.add(readReport(fresh.getReportJson()));
        fresh.setVersionsJson(mapper.writeValueAsString(versions));
        fresh.setReportJson(mapper.writeValueAsString(report));
        beforeFollowSave.accept(id);
        Review saved=repo.save(fresh);
        log.info("review.follow_up id={} versions={}", id, versions.size());
        return response(saved);
      } catch(NoSuchElementException e){
        throw e;
      } catch(Exception e){
        // 单行更新：失败时整条记录保持原样，不会留下“半条版本”。
        log.error("review.follow_up_failed id={}",id,e);
        throw new IllegalStateException("保存追问版本失败，旧报告未改变，请重试");
      }
    }
  }

  /**
   * 档案列表按创建时间倒序展示（最新在前）；界面编号按创建时间从早到晚计算：最早一份是 1 号，最新一份是 N 号。
   * 编号由当前列表实时计算，不落库；删除任意一份后，剩下的档案会自动重排为连续的 1..N。
   */
  public List<HistoryItem> history() {
    List<Review> sorted = newestFirst();
    int total = sorted.size();
    List<HistoryItem> items = new ArrayList<>();
    for (int i = 0; i < sorted.size(); i++) {
      Review r = sorted.get(i);
      try {
        Map<String,Object> p = mapper.readValue(r.getReportJson(), new TypeReference<>(){});
        String flat = r.getText().replaceAll("\\s+", " ");
        items.add(new HistoryItem(total - i, r.getId().toString(), r.getCreatedAt().toString(),
            flat.substring(0, Math.min(90, flat.length())),
            String.valueOf(p.getOrDefault("riskLevel", "low")),
            (Map<String,Object>) p.getOrDefault("counts", Map.of())));
      } catch (Exception e) {
        items.add(new HistoryItem(total - i, r.getId().toString(), r.getCreatedAt().toString(),
            r.getText(), "unknown", Map.of()));
      }
    }
    return items;
  }

  /** 按界面上的档案编号解析 UUID；编号无效时抛出带当前总数的 NoSuchElementException。 */
  public UUID idByNumber(int number) {
    List<Review> sorted = oldestFirst();
    if (number < 1 || number > sorted.size()) {
      throw new NoSuchElementException("档案编号 " + number + " 不存在，当前共 " + sorted.size() + " 份档案");
    }
    return sorted.get(number - 1).getId();
  }

  /** 返回某份档案的当前编号；找不到时返回 0。 */
  public int numberOf(UUID id) {
    List<Review> sorted = oldestFirst();
    for (int i = 0; i < sorted.size(); i++) {
      if (sorted.get(i).getId().equals(id)) return i + 1;
    }
    return 0;
  }

  private List<Review> oldestFirst() {
    return repo.findAll().stream().sorted(Comparator.comparing(Review::getCreatedAt)).toList();
  }
  private List<Review> newestFirst() {
    return repo.findAll().stream().sorted(Comparator.comparing(Review::getCreatedAt).reversed()).toList();
  }
  public ReviewResponse get(UUID id){return response(repo.findById(id).orElseThrow(()->new NoSuchElementException("审查记录不存在")));}
  /** 取原始档案，供集成层读取正文与检索来源。 */
  public Review find(UUID id){ return repo.findById(id).orElseThrow(()->new NoSuchElementException("审查记录不存在")); }
  /** 保存用户确认的验收标准；同一档案重复保存时覆盖为最新版本。 */
  public void saveAcceptance(UUID id, String acceptanceJson){
    // 与追问/删除共用档案锁：避免验收标准保存时把刚追加的版本写丢。
    synchronized (lockFor(id)) {
      Review r = find(id);
      r.setAcceptanceJson(acceptanceJson);
      r.setAcceptanceSavedAt(java.time.Instant.now());
      try { r.setAcceptanceTaskId(mapper.readTree(acceptanceJson).path("acceptance").path("taskId").asText(null)); } catch (Exception ignored) { }
      repo.save(r);
      log.info("acceptance.saved review={} chars={}", id, acceptanceJson == null ? 0 : acceptanceJson.length());
    }
  }
  /** 读取已保存的验收标准；没有时返回 saved=false，便于前端区分“从未保存”和“保存失败”。 */
  public Map<String,Object> getAcceptance(UUID id){
    Review r = find(id);
    if (r.getAcceptanceJson() == null) return Map.of("saved", false);
    try { return mapper.readValue(r.getAcceptanceJson(), new TypeReference<>(){}); }
    catch (Exception e) { throw new IllegalStateException("验收标准解析失败"); }
  }
  public void delete(UUID id){
    // 删除与追问保存持有同一把档案锁：删除先完成时，追问在锁内重读不到档案并返回 404。
    synchronized (lockFor(id)) {
      if (!repo.existsById(id)) throw new NoSuchElementException("审查记录不存在");
      beforeDelete.accept(id);
      repo.deleteById(id);
    }
    log.info("review.deleted id={}",id);
  }
  private String normalizePromptVersion(String value){ if ("original".equalsIgnoreCase(value) || "原Prompt".equals(value)) return "original"; return "revised"; }
  private Map<String,Object> readReport(String json){ try{return mapper.readValue(json,new TypeReference<>(){});}catch(Exception e){throw new IllegalStateException("审查报告解析失败");} }

  private ReviewResponse response(Review r){
    try{
      Map<String,Object> current = readReport(r.getReportJson());
      List<Map<String,Object>> versions = mapper.readValue(r.getVersionsJson(), new TypeReference<>(){});
      int total = versions.size() + 1;
      List<Map<String,Object>> labelled = new ArrayList<>();
      for (int i = 0; i < versions.size(); i++) labelled.add(withVersionMeta(versions.get(i), i + 1));
      Map<String,Object> currentWithMeta = withVersionMeta(current, total);
      return new ReviewResponse(r.getId().toString(), r.getText(), r.getMode(), r.getCreatedAt().toString(),
          currentWithMeta, labelled, total);
    } catch(Exception e){
      throw new IllegalStateException("审查报告解析失败");
    }
  }

  /**
   * 版本元数据：序号 + 生成时间 + 时间是否已知。
   * 修复前保存的旧报告没有 generatedAt，按规格显示为“历史时间未知”，
   * 而不是伪造一个时间。
   */
  private Map<String,Object> withVersionMeta(Map<String,Object> report, int version) {
    Map<String,Object> copy = new LinkedHashMap<>(report);
    Object generatedAt = report.get("generatedAt");
    boolean known = generatedAt instanceof String value && !value.isBlank();
    copy.put("versionLabel", "v" + version);
    copy.put("versionNumber", version);
    copy.put("generatedAt", known ? generatedAt : null);
    copy.put("timeKnown", known);
    return copy;
  }
}
