package com.pepe1603dev.todoapp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.pepe1603dev.todoapp.dto.AuthResponse;
import com.pepe1603dev.todoapp.entity.User;
import com.pepe1603dev.todoapp.exception.ApiException;
import com.pepe1603dev.todoapp.repository.UserRepository;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;
import com.pepe1603dev.todoapp.service.otp.OtpService;

import io.jsonwebtoken.Claims;

class AuthServiceRefreshTest {

    private UserRepository users;
    private JwtUtils jwt;
    private TokenRevocationService revocation;
    private AuthService service;
    private Claims claims;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        jwt = mock(JwtUtils.class);
        revocation = mock(TokenRevocationService.class);
        service = new AuthService(users, mock(PasswordEncoder.class), jwt, mock(OtpService.class),
                mock(OtpEmailService.class), mock(RedisTemplate.class), revocation);
        ReflectionTestUtils.setField(service, "maxSessionHours", 8L);
        ReflectionTestUtils.setField(service, "maxRefreshes", 3);

        User user = new User();
        user.setEmail("ana@test.dev");
        user.setFullName("Ana");
        when(users.findByEmail("ana@test.dev")).thenReturn(Optional.of(user));
        claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("ana@test.dev");
    }

    @Test
    void renewsWithinMaxSessionKeepingTheOriginalLoginTimeAndRevokingTheOldToken() {
        long loginAt = Instant.now().getEpochSecond() - 3600; // hace 1 h
        when(jwt.getAuthTime(claims)).thenReturn(loginAt);
        when(jwt.getRefreshCount(claims)).thenReturn(1);
        when(jwt.generateToken("ana@test.dev", loginAt, 2)).thenReturn("NEW-TOKEN");

        AuthResponse res = service.refresh(claims);

        assertEquals("NEW-TOKEN", res.getToken());
        verify(revocation).revoke(claims);
    }

    @Test
    void refusesToRenewOnceTheSessionIsOlderThanTheMaximum() {
        when(jwt.getAuthTime(claims)).thenReturn(Instant.now().getEpochSecond() - 9 * 3600); // hace 9 h

        ApiException ex = assertThrows(ApiException.class, () -> service.refresh(claims));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        verify(revocation, never()).revoke(claims);
        verify(jwt, never()).generateToken(anyString(), anyLong(), anyInt());
    }

    @Test
    void refusesTheFourthRenewalOfTheSameSession() {
        when(jwt.getAuthTime(claims)).thenReturn(Instant.now().getEpochSecond() - 60);
        when(jwt.getRefreshCount(claims)).thenReturn(3); // ya renovó 3 veces

        ApiException ex = assertThrows(ApiException.class, () -> service.refresh(claims));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        verify(revocation, never()).revoke(claims);
        verify(jwt, never()).generateToken(anyString(), anyLong(), anyInt());
    }
}
