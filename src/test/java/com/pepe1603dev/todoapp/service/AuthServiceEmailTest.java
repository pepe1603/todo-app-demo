package com.pepe1603dev.todoapp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.pepe1603dev.todoapp.dto.EmailRequest;
import com.pepe1603dev.todoapp.dto.ForgotPasswordRequest;
import com.pepe1603dev.todoapp.dto.LoginRequest;
import com.pepe1603dev.todoapp.dto.RegisterRequest;
import com.pepe1603dev.todoapp.dto.VerifyOtpRequest;
import com.pepe1603dev.todoapp.entity.User;
import com.pepe1603dev.todoapp.repository.UserRepository;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;
import com.pepe1603dev.todoapp.service.otp.OtpService;

/** Un email identifica a una sola cuenta: sin importar mayúsculas y reservado mientras el registro está pendiente. */
class AuthServiceEmailTest {

    @Test
    void todosLosDtoNormalizanElEmail() {
        RegisterRequest r = new RegisterRequest();
        r.setEmail("  Ana@Test.DEV ");
        LoginRequest l = new LoginRequest();
        l.setEmail("ANA@test.dev");
        VerifyOtpRequest v = new VerifyOtpRequest();
        v.setEmail("Ana@test.dev ");
        EmailRequest e = new EmailRequest();
        e.setEmail(" ana@TEST.dev");
        ForgotPasswordRequest f = new ForgotPasswordRequest();
        f.setEmail("ana@test.DEV");

        for (String email : new String[] { r.getEmail(), l.getEmail(), v.getEmail(), e.getEmail(), f.getEmail() }) {
            assertEquals("ana@test.dev", email);
        }
    }

    @Test
    void unEmailConRegistroPendienteQuedaReservado_noSeCreaNiSePisaLaCuenta() {
        UserRepository users = mock(UserRepository.class);
        OtpService otp = mock(OtpService.class);
        OtpEmailService mail = mock(OtpEmailService.class);
        @SuppressWarnings("unchecked")
        AuthService service = new AuthService(users, mock(PasswordEncoder.class), mock(JwtUtils.class), otp, mail,
                mock(RedisTemplate.class), mock(TokenRevocationService.class));

        User pending = new User();
        pending.setEmail("ana@test.dev");
        pending.setFullName("Ana");
        pending.setPassword("HASH-ORIGINAL");
        pending.setVerified(false);
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(pending));
        when(otp.canRequestOtp("ana@test.dev")).thenReturn(true);
        when(otp.generateOtp("ana@test.dev")).thenReturn("123456");

        RegisterRequest intruso = new RegisterRequest();
        intruso.setFullName("Otro");
        intruso.setEmail("ANA@test.dev");
        intruso.setPassword("OtraClave123");
        service.register(intruso);

        verify(users, never()).save(any());
        assertEquals("Ana", pending.getFullName());
        assertEquals("HASH-ORIGINAL", pending.getPassword());
        verify(mail).sendOtpEmail("ana@test.dev", "123456");
        verify(mail, never()).sendWelcome(anyString(), anyString());
    }
}
