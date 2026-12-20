package com.technopartner.todo_app.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.technopartner.todo_app.security.JwtUtils;
import com.technopartner.todo_app.security.RateLimiter;
import com.technopartner.todo_app.security.TokenRevocationService;
import com.technopartner.todo_app.service.AuthService;
import com.technopartner.todo_app.service.otp.OtpEmailService;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;

/** Logout: siempre 204; el aviso solo sale si el token era válido y seguía vigente. */
class AuthControllerLogoutTest {

    private JwtUtils jwt;
    private TokenRevocationService revocation;
    private OtpEmailService mail;
    private AuthController controller;
    private Claims claims;

    @BeforeEach
    void setUp() {
        jwt = mock(JwtUtils.class);
        revocation = mock(TokenRevocationService.class);
        mail = mock(OtpEmailService.class);
        controller = new AuthController(mock(AuthService.class), mock(RateLimiter.class), jwt, revocation, mail);
        claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("ana@test.dev");
    }

    @Test
    void tokenVigente_revocaYAvisa() {
        when(jwt.parse("T")).thenReturn(claims);
        when(revocation.isRevoked(claims)).thenReturn(false);

        assertEquals(204, controller.logout("Bearer T").getStatusCode().value());
        verify(revocation).revoke(claims);
        verify(mail).sendNotice(org.mockito.ArgumentMatchers.eq("ana@test.dev"), anyString(), anyString());
    }

    @Test
    void tokenYaCerrado_noRepiteElAviso() {
        when(jwt.parse("T")).thenReturn(claims);
        when(revocation.isRevoked(claims)).thenReturn(true);

        assertEquals(204, controller.logout("Bearer T").getStatusCode().value());
        verify(mail, never()).sendNotice(anyString(), anyString(), anyString());
    }

    @Test
    void tokenInvalidoOSinCabecera_204SinAviso() {
        when(jwt.parse("MALO")).thenThrow(new JwtException("x"));

        assertEquals(204, controller.logout("Bearer MALO").getStatusCode().value());
        assertEquals(204, controller.logout(null).getStatusCode().value());
        verify(mail, never()).sendNotice(anyString(), anyString(), anyString());
    }
}
