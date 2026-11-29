package com.sajith.quotaguard.limiter;

import static org.junit.jupiter.api.Assertions.*;

import com.sajith.quotaguard.entity.Tenant;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
// The 2 s timeouts are test-only: this test proves atomicity (exactly 100 admitted
// out of 500 concurrent calls), not that a loaded dev machine answers within the
// 200 ms production budget. Production keeps 200 ms in application.properties.
@TestPropertySource(
    properties = {
        "quotaguard.limiter=redis",
        "spring.data.redis.timeout=2s",
        "spring.data.redis.connect-timeout=2s",
    }
)
class RedisRateLimiterTest {

    // Concrete type on purpose: if the Redis bean is not wired, the context fails to load
    // instead of the test quietly running against the in-memory limiter.
    @Autowired
    RedisRateLimiter limiter;

    @Test
    void concurrentConsume_neverOverAdmits() throws Exception {
        Tenant t = new Tenant();
        t.setId(ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE)); // fresh bucket every run
        t.setCapacity(100);
        t.setRefillPerSec(0);

        // Warm-up on a separate tenant so the Redis connection is open before the
        // burst. The 200 ms timeout also covers the connect handshake, which can
        // be slower than that on a cold start, so retry until one call succeeds.
        Tenant warmUp = new Tenant();
        warmUp.setId(ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE));
        warmUp.setCapacity(1);
        warmUp.setRefillPerSec(1);
        warmUp(warmUp);

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger admitted = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();

        for (int i = 0; i < 500; i++) {
            pool.submit(() -> {
                start.await();
                try {
                    if (limiter.tryConsume(t).allowed()) admitted.incrementAndGet();
                } catch (RuntimeException e) {
                    // Without this, a failed call vanishes inside the Future and
                    // shows up only as a lower admitted count.
                    errors.incrementAndGet();
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(20, TimeUnit.SECONDS));
        assertEquals(0, errors.get(), "limiter calls threw (e.g. Redis timeout)");
        assertEquals(100, admitted.get());
    }

    private void warmUp(Tenant tenant) throws InterruptedException {
        LimiterUnavailableException last = null;
        for (int attempt = 0; attempt < 20; attempt++) {
            try {
                limiter.tryConsume(tenant);
                return;
            } catch (LimiterUnavailableException e) {
                last = e;
                Thread.sleep(250);
            }
        }
        fail("Redis never became reachable for warm-up", last);
    }
}
