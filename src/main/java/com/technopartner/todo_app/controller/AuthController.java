package com.technopartner.todo_app.controller;

import com.technopartner.todo_app.dto.*;
import com.technopartner.todo_app.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import java.time.Duration;

import org.springframework.http.ResponseEntity;
import com.technopartner.todo_app.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    
    private final AuthService authService;
    private final RateLimiter rateLimiter;
    
    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        rateLimiter.hit("register:" + http.getRemoteAddr(), 5, Duration.ofHours(1));
        return ResponseEntity.ok(authService.register(request));
    }
    
    @PostMapping("/verify")
    public ResponseEntity<AuthResponse> verify(@Valid @RequestBody VerifyOtpRequest request) {
        return ResponseEntity.ok(authService.verifyOtp(request));
    }
    
    @PostMapping("/resend-otp")
    public ResponseEntity<String> resendOtp(@Valid @RequestBody EmailRequest email) {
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
    public ResponseEntity<PasswordResetResponse> verifyResetCode(@Valid @RequestBody VerifyResetCodeRequest request) {
        return ResponseEntity.ok(authService.verifyResetCode(request.getCode()));
    }
    
    @PostMapping("/reset-password")
    public ResponseEntity<PasswordResetResponse> resetPassword(@Valid @RequestBody ResetPasswordFinishRequest request) {
        return ResponseEntity.ok(authService.resetPassword(request.getResetToken(), request.getNewPassword()));
    }
}