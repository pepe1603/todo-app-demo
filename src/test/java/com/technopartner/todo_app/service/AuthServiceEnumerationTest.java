package com.technopartner.todo_app.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.technopartner.todo_app.dto.LoginRequest;
import com.technopartner.todo_app.dto.RegisterRequest;
import com.technopartner.todo_app.dto.RegisterResponse;
import com.technopartner.todo_app.entity.User;
import com.technopartner.todo_app.exception.ApiException;
import com.technopartner.todo_app.repository.UserRepository;
import com.technopartner.todo_app.security.JwtUtils;
import com.technopartner.todo_app.service.otp.OtpEmailService;
import com.technopartner.todo_app.service.otp.OtpService;

/** El sistema no debe revelar si un email está registrado. */
class AuthServiceEnumerationTest {

    private UserRepository users;
    private PasswordEncoder encoder;
    private OtpService otp;
    private OtpEmailService mail;
    private RedisTemplate<String, String> redis;
    private AuthService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        encoder = mock(PasswordEncoder.class);
        otp = mock(OtpService.class);
        mail = mock(OtpEmailService.class);
        redis = mock(RedisTemplate.class);
        service = new AuthService(users, encoder, mock(JwtUtils.class), otp, mail, redis, mock(com.technopartner.todo_app.security.TokenRevocationService.class));
        when(encoder.encode(anyString())).thenReturn("HASH");
    }

    private RegisterRequest register(String email) {
        RegisterRequest r = new RegisterRequest();
        r.setFullName("Ana");
        r.setEmail(email);
        r.setPassword("Secreto123");
        return r;
    }

    private LoginRequest login(String email, String pw) {
        LoginRequest r = new LoginRequest();
        r.setEmail(email);
        r.setPassword(pw);
        return r;
    }

    @Test
    void registeringAnExistingVerifiedEmailLooksLikeSuccessAndSendsNothing() {
        User existing = new User();
        existing.setEmail("ana@test.dev");
        existing.setVerified(true);
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(existing));

        RegisterResponse res = service.register(register("ana@test.dev"));

        assertEquals(service.register(register("nuevo@test.dev")).getMessage(), res.getMessage());
        verify(users, never()).save(argThat(u -> "ana@test.dev".equals(u.getEmail())));
        verify(mail, never()).sendOtpEmail(anyString(), anyString());
    }

    @Test
    void unknownEmailAndWrongPasswordFailIdentically() {
        User user = new User();
        user.setEmail("ana@test.dev");
        user.setPassword("HASH");
        user.setVerified(true);
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(user));
        when(users.findByEmail("nadie@test.dev")).thenReturn(Optional.empty());
        when(encoder.matches(anyString(), anyString())).thenReturn(false);

        BadCredentialsException a = assertThrows(BadCredentialsException.class, () -> service.login(login("ana@test.dev", "mala")));
        BadCredentialsException b = assertThrows(BadCredentialsException.class, () -> service.login(login("nadie@test.dev", "mala")));
        assertEquals(a.getMessage(), b.getMessage());
        // También se comprobó una contraseña cuando el usuario no existe (iguala el tiempo).
        verify(encoder, org.mockito.Mockito.times(2)).matches(anyString(), anyString());
    }

    @Test
    void unverifiedMessageOnlyAfterCorrectPassword() {
        User user = new User();
        user.setEmail("ana@test.dev");
        user.setPassword("HASH");
        user.setVerified(false);
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(user));
        when(encoder.matches("buena", "HASH")).thenReturn(true);
        when(encoder.matches("mala", "HASH")).thenReturn(false);

        assertThrows(BadCredentialsException.class, () -> service.login(login("ana@test.dev", "mala")));
        ApiException ex = assertThrows(ApiException.class, () -> service.login(login("ana@test.dev", "buena")));
        assertTrue(ex.getMessage().contains("verifica"));
    }

    @Test
    void resendOtpForUnknownEmailIsSilent() {
        when(users.findByEmail("nadie@test.dev")).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> service.resendOtp("nadie@test.dev"));
        verify(mail, never()).sendOtpEmail(anyString(), anyString());
    }

    @Test
    void forgotPasswordAnswersTheSameForUnknownAndForRecentlyRequestedAccounts() {
        User verified = new User();
        verified.setEmail("ana@test.dev");
        verified.setVerified(true);
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(verified));
        when(users.findByEmail("nadie@test.dev")).thenReturn(Optional.empty());
        when(redis.hasKey("reset:rate:ana@test.dev")).thenReturn(true); // ya pidió un código hace poco

        var recent = service.requestPasswordReset("ana@test.dev");
        var unknown = service.requestPasswordReset("nadie@test.dev");

        assertEquals(unknown.getMessage(), recent.getMessage());
        assertEquals(unknown.isSuccess(), recent.isSuccess());
    }

    @Test
    void passwordsOver72BytesAreRejectedWithAClearError() {
        RegisterRequest r = register("largo@test.dev");
        r.setPassword("é".repeat(40)); // 40 caracteres pero 80 bytes
        assertThrows(com.technopartner.todo_app.exception.ApiException.class, () -> service.register(r));
        assertThrows(com.technopartner.todo_app.exception.ApiException.class,
                () -> service.resetPassword("token", "é".repeat(40)));
    }
}
