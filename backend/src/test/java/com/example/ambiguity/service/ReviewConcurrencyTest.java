package com.example.ambiguity.service;

import com.example.ambiguity.dto.ReviewDtos.ReviewResponse;
import com.example.ambiguity.model.Review;
import com.example.ambiguity.repository.ReviewRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 档案删除与追问的一致性测试（对应复测报告 P1/P2）：
 * - 两者共用同一把档案锁，保存前在锁内重新读取，已删除档案不会复活；
 * - 删除先完成时追问返回 404；追问先完成时版本保留，随后的删除把档案整条移除；
 * - 二者同时进入保存阶段时由锁串行，不存在“删除后旧实体写回”的竞争窗口；
 * - 锁表固定 64 个分段锁，不随已追问档案数量增长。
 */
@SpringBootTest(properties = {
    "app.ai-mode=mock",
    "spring.datasource.url=jdbc:h2:mem:review_concurrency_test;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "app.agent.log-dir=target/test-logs"
})
class ReviewConcurrencyTest {
  private static final String TEXT = "用户登录后可以提交预约，管理员只能查看本部门数据。";
  private static final String SEED_REPORT = "{\"summary\":\"初始报告\",\"riskLevel\":\"low\","
      + "\"counts\":{\"high\":0,\"medium\":0,\"low\":0},\"issues\":[],"
      + "\"promptVersion\":\"revised\",\"generatedAt\":\"2026-12-15T00:00:00Z\"}";

  @Autowired ReviewService reviews;
  @Autowired ReviewRepository repository;

  @BeforeEach
  void setUp() {
    repository.deleteAll();
    reviews.beforeFollowSave = id -> {};
    reviews.beforeDelete = id -> {};
  }

  @AfterEach
  void tearDown() {
    reviews.beforeFollowSave = id -> {};
    reviews.beforeDelete = id -> {};
  }

  @Test
  void deleteFirstThenFollowReturns404() {
    Review archive = seed();

    reviews.delete(archive.getId());

    assertThrows(NoSuchElementException.class, () -> reviews.follow(archive.getId(), "哪些条件需要进一步明确？"));
    assertTrue(repository.findById(archive.getId()).isEmpty());
  }

  @Test
  void followFirstThenDeleteRemovesArchive() {
    Review archive = seed();

    ReviewResponse version = reviews.follow(archive.getId(), "哪些条件需要进一步明确？");
    assertEquals(2, version.currentVersion());
    assertEquals(1, version.versions().size());

    reviews.delete(archive.getId());
    assertTrue(repository.findById(archive.getId()).isEmpty(), "已删除档案不应复活");
  }

  /** 删除已持有档案锁：等待中的追问在锁内重读不到档案，返回 404 而不是把旧实体写回。 */
  @Test
  void deleteHoldingLockMakesWaitingFollowReturn404() throws Exception {
    Review archive = seed();
    CountDownLatch deleteHoldsLock = new CountDownLatch(1);
    CountDownLatch releaseDelete = new CountDownLatch(1);
    reviews.beforeDelete = id -> {
      deleteHoldsLock.countDown();
      awaitLatch(releaseDelete);
    };
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<?> deleting = pool.submit(() -> { reviews.delete(archive.getId()); return null; });
      assertTrue(deleteHoldsLock.await(5, TimeUnit.SECONDS), "删除应已拿到档案锁并进入删除前钩子");

      Future<ReviewResponse> following = pool.submit(() -> reviews.follow(archive.getId(), "哪些条件需要进一步明确？"));
      Thread.sleep(250);
      releaseDelete.countDown();

      ExecutionException error = assertThrows(ExecutionException.class,
          () -> following.get(15, TimeUnit.SECONDS));
      assertInstanceOf(NoSuchElementException.class, error.getCause(), "删除先完成后追问应返回 404");
      deleting.get(15, TimeUnit.SECONDS);
      assertTrue(repository.findById(archive.getId()).isEmpty());
    } finally {
      releaseDelete.countDown();
      pool.shutdownNow();
    }
  }

  /** 追问已持有档案锁：删除必须等待保存完成后再删除，二者不会交错成半条记录。 */
  @Test
  void followHoldingLockBlocksDeleteUntilSaveCompletes() throws Exception {
    Review archive = seed();
    CountDownLatch followHoldsLock = new CountDownLatch(1);
    CountDownLatch releaseFollow = new CountDownLatch(1);
    reviews.beforeFollowSave = id -> {
      followHoldsLock.countDown();
      awaitLatch(releaseFollow);
    };
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<ReviewResponse> following = pool.submit(() -> reviews.follow(archive.getId(), "哪些条件需要进一步明确？"));
      assertTrue(followHoldsLock.await(5, TimeUnit.SECONDS), "追问应已拿到档案锁并进入保存前钩子");

      Future<?> deleting = pool.submit(() -> { reviews.delete(archive.getId()); return null; });
      Thread.sleep(250);
      assertFalse(deleting.isDone(), "追问保存期间删除必须等待同一把档案锁");

      releaseFollow.countDown();
      assertNotNull(following.get(15, TimeUnit.SECONDS));
      deleting.get(15, TimeUnit.SECONDS);
      assertTrue(repository.findById(archive.getId()).isEmpty());
    } finally {
      releaseFollow.countDown();
      pool.shutdownNow();
    }
  }

  /** 反复并发执行追问与删除：无论谁先拿到锁，档案最终都不存在，不会出现已删除档案复活。 */
  @Test
  void concurrentFollowAndDeleteNeverResurrectsArchive() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (int i = 0; i < 20; i++) {
        Review archive = seed();
        CountDownLatch start = new CountDownLatch(1);
        Future<String> following = pool.submit(() -> {
          start.await();
          try {
            reviews.follow(archive.getId(), "哪些条件需要进一步明确？");
            return "followed";
          } catch (NoSuchElementException e) {
            return "missing";
          }
        });
        Future<String> deleting = pool.submit(() -> {
          start.await();
          reviews.delete(archive.getId());
          return "deleted";
        });
        start.countDown();

        assertEquals("deleted", deleting.get(20, TimeUnit.SECONDS));
        String outcome = following.get(20, TimeUnit.SECONDS);
        assertTrue(List.of("followed", "missing").contains(outcome));
        assertTrue(repository.findById(archive.getId()).isEmpty(), "第 " + i + " 轮：已删除档案不应复活");
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void lockTableIsFixedStripesAndDoesNotGrowWithArchives() throws Exception {
    Field field = ReviewService.class.getDeclaredField("archiveLocks");
    field.setAccessible(true);
    Object[] locks = (Object[]) field.get(reviews);
    assertEquals(64, locks.length);

    for (int i = 0; i < 70; i++) {
      Review archive = seed();
      reviews.follow(archive.getId(), "哪些条件需要进一步明确？");
    }

    assertSame(locks, field.get(reviews), "锁表应为固定数组，不随已追问档案数量增长");
    assertEquals(64, ((Object[]) field.get(reviews)).length);
  }

  private Review seed() {
    return repository.save(new Review(TEXT, "全面审查", SEED_REPORT));
  }

  private static void awaitLatch(CountDownLatch latch) {
    try {
      if (!latch.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("测试闩锁等待超时");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("测试闩锁被中断", e);
    }
  }
}
