package com.pepe1603dev.todoapp.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import com.pepe1603dev.todoapp.dto.RegisterRequest;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.RateLimiter;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import com.pepe1603dev.todoapp.service.AuthService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;

import jakarta.servlet.http.HttpServletRequest;

/** Cada registro pendiente reenvía un código: además del límite por IP hay uno por email. */
class AuthControllerRegisterTest {

    @Test
    void registroLimitaPorIpYPorEmailNormalizado() {
        RateLimiter limiter = mock(RateLimiter.class);
        AuthController controller = new AuthController(mock(AuthService.class), limiter, mock(JwtUtils.class),
                mock(TokenRevocationService.class), mock(OtpEmailService.class));
        HttpServletRequest http = mock(HttpServletRequest.class);
        org.mockito.Mockito.when(http.getRemoteAddr()).thenReturn("1.2.3.4");
        RegisterRequest req = new RegisterRequest();
        req.setEmail(" Ana@Test.DEV ");

        controller.register(req, http);

        verify(limiter).hit(eq("register:1.2.3.4"), anyInt(), any());
        verify(limiter).hit(eq("register-email:ana@test.dev"), eq(3), any());
    }
}
