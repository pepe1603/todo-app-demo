package com.technopartner.todo_app.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import io.jsonwebtoken.Claims;

class TokenRevocationServiceTest {

    private final Map<String, String> store = new HashMap<>();
    private TokenRevocationService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenAnswer(i -> store.get(i.<String>getArgument(0)));
        when(redis.hasKey(anyString())).thenAnswer(i -> store.containsKey(i.<String>getArgument(0)));
        doAnswer(i -> store.put(i.getArgument(0), i.getArgument(1)))
                .when(ops).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        service = new TokenRevocationService(redis);
        ReflectionTestUtils.setField(service, "jwtExpirationMs", 900_000L);
    }

    private Claims claims(String jti, String email, long issuedAtMs) {
        Claims c = mock(Claims.class);
        when(c.getId()).thenReturn(jti);
        when(c.getSubject()).thenReturn(email);
        when(c.getIssuedAt()).thenReturn(new Date(issuedAtMs));
        when(c.getExpiration()).thenReturn(new Date(System.currentTimeMillis() + 600_000));
        return c;
    }

    @Test
    void logoutRevokesOnlyThatToken() {
        Claims a = claims("jti-a", "ana@test.dev", System.currentTimeMillis());
        Claims b = claims("jti-b", "ana@test.dev", System.currentTimeMillis());
        assertFalse(service.isRevoked(a));

        service.revoke(a);

        assertTrue(service.isRevoked(a));
        assertFalse(service.isRevoked(b));
    }

    @Test
    void passwordChangeRevokesOlderTokensButNotNewOnes() {
        long now = System.currentTimeMillis();
        Claims old = claims("old", "ana@test.dev", now - 60_000);

        service.revokeAllFor("ana@test.dev");

        assertTrue(service.isRevoked(old));
        assertFalse(service.isRevoked(claims("new", "ana@test.dev", now + 5_000)));
        assertFalse(service.isRevoked(claims("other", "luis@test.dev", now - 60_000)));
    }
}
