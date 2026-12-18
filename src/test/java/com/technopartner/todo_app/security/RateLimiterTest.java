package com.technopartner.todo_app.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;

import com.technopartner.todo_app.exception.ApiException;

class RateLimiterTest {

    private final Map<String, Long> counters = new HashMap<>();
    private RateLimiter limiter;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenAnswer(i -> counters.merge(i.<String>getArgument(0), 1L, Long::sum));
        when(redis.getExpire(anyString(), any(TimeUnit.class))).thenReturn(900L);
        when(redis.delete(anyString())).thenAnswer(i -> counters.remove(i.<String>getArgument(0)) != null);
        limiter = new RateLimiter(redis);
    }

    @Test
    void blocksAfterMaxAttemptsWith429() {
        for (int i = 0; i < 5; i++) assertDoesNotThrow(() -> limiter.hit("login:1.1.1.1:a@b.c", 5, Duration.ofMinutes(15)));
        ApiException ex = assertThrows(ApiException.class, () -> limiter.hit("login:1.1.1.1:a@b.c", 5, Duration.ofMinutes(15)));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
    }

    @Test
    void resetAllowsNewAttemptsAndKeysAreIndependent() {
        for (int i = 0; i < 5; i++) limiter.hit("k1", 5, Duration.ofMinutes(15));
        assertDoesNotThrow(() -> limiter.hit("k2", 5, Duration.ofMinutes(15)));
        limiter.reset("k1");
        assertDoesNotThrow(() -> limiter.hit("k1", 5, Duration.ofMinutes(15)));
    }
}
