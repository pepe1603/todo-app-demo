package com.technopartner.todo_app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.technopartner.todo_app.dto.PasswordResetResponse;
import com.technopartner.todo_app.entity.User;
import com.technopartner.todo_app.repository.UserRepository;
import com.technopartner.todo_app.service.otp.OtpEmailService;

class AuthServiceResetFlowTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private ValueOperations<String, String> ops;
    private AuthService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        service = new AuthService(userRepository, passwordEncoder, null, null,
                mock(OtpEmailService.class), redis, mock(com.technopartner.todo_app.security.TokenRevocationService.class));
    }

    @Test
    void validCodeIsExchangedForResetToken() {
        when(ops.getAndDelete("reset:code:ABC12345")).thenReturn("ana@test.dev");

        PasswordResetResponse res = service.verifyResetCode("ABC12345");

        assertTrue(res.isSuccess());
        assertNotNull(res.getResetToken());
        verify(ops).set(eq("reset:token:" + res.getResetToken()), eq("ana@test.dev"), anyLong(), eq(TimeUnit.MINUTES));
    }

    @Test
    void unknownCodeIsRejected() {
        when(ops.getAndDelete(any())).thenReturn(null);
        assertFalse(service.verifyResetCode("NOPE").isSuccess());
    }

    @Test
    void resetTokenWorksOnceAndSecondUseFails() {
        User user = new User();
        user.setEmail("ana@test.dev");
        when(ops.getAndDelete("reset:token:T1")).thenReturn("ana@test.dev", (String) null);
        when(userRepository.findByEmail("ana@test.dev")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("newpass1")).thenReturn("HASH");

        assertTrue(service.resetPassword("T1", "newpass1").isSuccess());
        assertEquals("HASH", user.getPassword());
        assertFalse(service.resetPassword("T1", "newpass1").isSuccess());
    }
}
