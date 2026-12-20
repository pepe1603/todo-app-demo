package com.pepe1603dev.todoapp.controller;

import com.pepe1603dev.todoapp.dto.*;
import com.pepe1603dev.todoapp.service.AuthService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import java.time.Duration;

import org.springframework.http.ResponseEntity;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.RateLimiter;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import io.jsonwebtoken.JwtException;
import org.springframework.web.bind.annotation.RequestHeader;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    
    private final AuthService authService;
    private final RateLimiter rateLimiter;
    private final JwtUtils jwtUtils;
    private final TokenRevocationService tokenRevocationService;
    private final OtpEmailService otpEmailService;
    
    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        rateLimiter.hit("register:" + http.getRemoteAddr(), 5, Duration.ofHours(1));
        // Por email (exista o no): cada registro pendiente reenvía un código, esto frena el spam y los pisotones.
        rateLimiter.hit("register-email:" + request.getEmail(), 3, Duration.ofHours(1));
        return ResponseEntity.ok(authService.register(request));
    }
    
    @PostMapping("/verify")
    public ResponseEntity<AuthResponse> verify(@Valid @RequestBody VerifyOtpRequest request) {
        rateLimiter.hit("verify:" + request.getEmail().trim().toLowerCase(), 10, Duration.ofMinutes(15));
        return ResponseEntity.ok(authService.verifyOtp(request));
    }
    
    /** Renueva el JWT vigente (la ruta exige autenticación en SecurityConfig). */
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@RequestHeader("Authorization") String authHeader) {
        io.jsonwebtoken.Claims claims = jwtUtils.parse(authHeader.substring(7));
        return ResponseEntity.ok(authService.refresh(claims));
    }

    /** Cierra la sesión: el JWT enviado deja de valer. Siempre 204, sea o no válido el token. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                io.jsonwebtoken.Claims claims = jwtUtils.parse(authHeader.substring(7));
                if (!tokenRevocationService.isRevoked(claims)) { // un token ya cerrado no repite el aviso
                    tokenRevocationService.revoke(claims);
                    otpEmailService.sendNotice(claims.getSubject(), "Cierre de sesión", "Se cerró la sesión de tu cuenta");
                }
            } catch (JwtException | IllegalArgumentException ignored) {
                // token inválido o caducado: no hay nada que revocar
            }
        }
        return ResponseEntity.noContent().build();
    }

    /** Cierra la sesión en todos los dispositivos (la ruta exige autenticación en SecurityConfig). */
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(@RequestHeader("Authorization") String authHeader) {
        io.jsonwebtoken.Claims claims = jwtUtils.parse(authHeader.substring(7));
        String email = claims.getSubject();
        rateLimiter.hit("logout-all:" + email, 5, Duration.ofHours(1)); // cada llamada manda un correo
        tokenRevocationService.revokeAllFor(email);
        tokenRevocationService.revoke(claims); // iat tiene precisión de segundos: este token se revoca aparte
        otpEmailService.sendNotice(email, "Sesiones cerradas", "Se cerró la sesión en todos tus dispositivos");
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-otp")
    public ResponseEntity<String> resendOtp(@Valid @RequestBody EmailRequest email) {
        rateLimiter.hit("resend:" + email.getEmail().trim().toLowerCase(), 3, Duration.ofHours(1));
        authService.resendOtp(email.getEmail());
        return ResponseEntity.ok("Código OTP enviado");
    }
    
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        // IP + email: frena la fuerza bruta sin que un atacante bloquee a otros usuarios desde otra IP.
        String key = "login:" + http.getRemoteAddr() + ":" + request.getEmail().toLowerCase();
        rateLimiter.hit(key, 5, Duration.ofMinutes(15));
        AuthResponse response = authService.login(request);
        rateLimiter.reset(key);
        return ResponseEntity.ok(response);
    }
    
@PostMapping("/forgot-password")
    public ResponseEntity<PasswordResetResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        return ResponseEntity.ok(authService.requestPasswordReset(request.getEmail()));
    }
    
    @PostMapping("/verify-reset-code")
    public ResponseEntity<PasswordResetResponse> verifyResetCode(
            @Valid @RequestBody VerifyResetCodeRequest request, HttpServletRequest http) {
        // El código de 8 caracteres no se puede adivinar a ritmo humano, pero sí a ritmo de script.
        rateLimiter.hit("reset-code:" + http.getRemoteAddr(), 10, Duration.ofMinutes(15));
        return ResponseEntity.ok(authService.verifyResetCode(request.getCode()));
    }
    
    @PostMapping("/reset-password")
    public ResponseEntity<PasswordResetResponse> resetPassword(@Valid @RequestBody ResetPasswordFinishRequest request) {
        return ResponseEntity.ok(authService.resetPassword(request.getResetToken(), request.getNewPassword()));
    }
}