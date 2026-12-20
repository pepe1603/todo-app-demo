package com.pepe1603dev.todoapp.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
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

import com.pepe1603dev.todoapp.dto.LoginRequest;
import com.pepe1603dev.todoapp.dto.VerifyOtpRequest;
import com.pepe1603dev.todoapp.entity.User;
import com.pepe1603dev.todoapp.exception.ApiException;
import com.pepe1603dev.todoapp.repository.UserRepository;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;
import com.pepe1603dev.todoapp.service.otp.OtpService;

/** Se avisa por correo solo cuando el login o la verificación de cuenta tienen éxito. */
class AuthServiceNoticeTest {

    private UserRepository users;
    private PasswordEncoder encoder;
    private OtpService otp;
    private OtpEmailService mail;
    private AuthService service;
    private User user;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        encoder = mock(PasswordEncoder.class);
        otp = mock(OtpService.class);
        mail = mock(OtpEmailService.class);
        service = new AuthService(users, encoder, mock(JwtUtils.class), otp, mail,
                mock(RedisTemplate.class), mock(TokenRevocationService.class));
        user = new User();
        user.setEmail("ana@test.dev");
        user.setPassword("HASH");
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(user));
    }

    private LoginRequest login(String pw) {
        LoginRequest r = new LoginRequest();
        r.setEmail("ana@test.dev");
        r.setPassword(pw);
        return r;
    }

    private VerifyOtpRequest verifyReq() {
        VerifyOtpRequest r = new VerifyOtpRequest();
        r.setEmail("ana@test.dev");
        r.setOtp("123456");
        return r;
    }

    @Test
    void loginCorrecto_avisa() {
        user.setVerified(true);
        when(encoder.matches("buena", "HASH")).thenReturn(true);
        service.login(login("buena"));
        verify(mail).sendNotice(org.mockito.ArgumentMatchers.eq("ana@test.dev"), anyString(), anyString());
    }

    @Test
    void loginFallidoOSinVerificar_noAvisa() {
        user.setVerified(false);
        when(encoder.matches("buena", "HASH")).thenReturn(true);
        assertThrows(BadCredentialsException.class, () -> service.login(login("mala")));
        assertThrows(ApiException.class, () -> service.login(login("buena")));
        verify(mail, never()).sendNotice(anyString(), anyString(), anyString());
    }

    @Test
    void cuentaVerificada_avisa() {
        user.setVerified(false);
        user.setFullName("Ana");
        when(otp.validateOtp("ana@test.dev", "123456")).thenReturn(true);
        service.verifyOtp(verifyReq());
        verify(mail).sendWelcome("ana@test.dev", "Ana");
    }

    @Test
    void otpIncorrecto_noAvisa() {
        user.setVerified(false);
        when(otp.validateOtp("ana@test.dev", "123456")).thenReturn(false);
        assertThrows(ApiException.class, () -> service.verifyOtp(verifyReq()));
        verify(mail, never()).sendWelcome(anyString(), anyString());
    }
}
