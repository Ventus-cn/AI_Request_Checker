package com.example.ambiguity.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {
  private final RateLimiter limiter = new RateLimiter();

  @BeforeEach
  void setUp() {
    ReflectionTestUtils.setField(limiter, "enabled", true);
    ReflectionTestUtils.setField(limiter, "windowMs", 200L);
    ReflectionTestUtils.setField(limiter, "reviewsLimit", 2);
    ReflectionTestUtils.setField(limiter, "acceptanceLimit", 10);
    ReflectionTestUtils.setField(limiter, "agentLimit", 20);
    limiter.reset();
  }

  @Test
  void blocksRequestsBeyondLimitAndRecoversAfterWindow() throws Exception {
    assertTrue(limiter.check("reviews", "127.0.0.1").allowed());
    assertTrue(limiter.check("reviews", "127.0.0.1").allowed());
    RateLimiter.Decision blocked = limiter.check("reviews", "127.0.0.1");
    assertFalse(blocked.allowed());
    assertEquals(2, blocked.limit());
    assertTrue(blocked.retryAfterSeconds() >= 1);

    Thread.sleep(260);
    assertTrue(limiter.check("reviews", "127.0.0.1").allowed());
  }

  @Test
  void isolatesClientsAndBuckets() {
    assertTrue(limiter.check("reviews", "127.0.0.1").allowed());
    assertTrue(limiter.check("reviews", "127.0.0.1").allowed());
    assertFalse(limiter.check("reviews", "127.0.0.1").allowed());
    assertTrue(limiter.check("reviews", "10.0.0.2").allowed());
    assertTrue(limiter.check("acceptance", "127.0.0.1").allowed());
  }

  @Test
  void mapsPathsToBuckets() {
    assertEquals("reviews", limiter.bucketOf("/api/reviews"));
    assertEquals("reviews", limiter.bucketOf("/api/reviews/upload"));
    assertEquals("acceptance", limiter.bucketOf("/api/acceptance/runs"));
    assertEquals("agent", limiter.bucketOf("/api/agent/runs"));
    assertNull(limiter.bucketOf("/api/rag/search"));
  }

  @Test
  void disabledLimiterAlwaysAllows() {
    ReflectionTestUtils.setField(limiter, "enabled", false);
    for (int i = 0; i < 10; i++) {
      assertTrue(limiter.check("reviews", "127.0.0.1").allowed());
    }
  }
}
