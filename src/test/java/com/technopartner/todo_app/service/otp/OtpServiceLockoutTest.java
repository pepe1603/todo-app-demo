package com.technopartner.todo_app.service.otp;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

class OtpServiceLockoutTest {

    private final Map<String, String> store = new HashMap<>();
    private OtpService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenAnswer(i -> store.get(i.<String>getArgument(0)));
        when(ops.increment(anyString())).thenAnswer(i ->
                Long.valueOf(store.merge(i.<String>getArgument(0), "1", (o, n) -> String.valueOf(Long.parseLong(o) + 1))));
        org.mockito.Mockito.doAnswer(i -> store.put(i.getArgument(0), i.getArgument(1)))
                .when(ops).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        when(redis.delete(anyString())).thenAnswer(i -> store.remove(i.<String>getArgument(0)) != null);

        service = new OtpService(redis);
        ReflectionTestUtils.setField(service, "otpLength", 6);
        ReflectionTestUtils.setField(service, "expirationMinutes", 5);
        ReflectionTestUtils.setField(service, "maxAttempts", 3);
    }

    @Test
    void correctCodeAfterMaxWrongAttemptsIsRejected() {
        String otp = service.generateOtp("ana@test.dev");
        String wrong = otp.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < 3; i++) {
            assertFalse(service.validateOtp("ana@test.dev", wrong));
        }
        // El código real ya no sirve: hay que pedir uno nuevo.
        assertFalse(service.validateOtp("ana@test.dev", otp));
    }

    @Test
    void askingForANewCodeDoesNotGiveMoreAttempts() {
        String first = service.generateOtp("ana@test.dev");
        for (int i = 0; i < 3; i++) service.validateOtp("ana@test.dev", first.equals("000000") ? "111111" : "000000");

        // Reenviar tras el bloqueo no sirve: ni el código nuevo, aunque sea el correcto, se acepta.
        String second = service.generateOtp("ana@test.dev");
        assertFalse(service.validateOtp("ana@test.dev", second));
    }

    @Test
    void aSuccessfulVerificationClearsTheCounter() {
        String otp = service.generateOtp("ana@test.dev");
        service.validateOtp("ana@test.dev", otp.equals("000000") ? "111111" : "000000");
        assertTrue(service.validateOtp("ana@test.dev", otp));
        assertTrue(service.getRemainingAttempts("ana@test.dev") == 3);
    }
}
