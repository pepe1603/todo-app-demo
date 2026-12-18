package com.technopartner.todo_app.service;

import com.technopartner.todo_app.dto.*;
import com.technopartner.todo_app.entity.User;
import com.technopartner.todo_app.exception.ApiException;
import com.technopartner.todo_app.repository.UserRepository;
import com.technopartner.todo_app.security.JwtUtils;
import com.technopartner.todo_app.service.otp.OtpEmailService;
import com.technopartner.todo_app.service.otp.OtpService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.UUID;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {
    
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final AuthenticationManager authenticationManager;
    private final OtpService otpService;
    private final OtpEmailService otpEmailService;
    private final RedisTemplate<String, String> redisTemplate;
    
    // Claves Redis del flujo de recuperación (todas con TTL):
    //   reset:code:{CODIGO}   -> email   (código enviado por correo, 15 min)
    //   reset:token:{UUID}    -> email   (resetToken de un solo uso, 10 min)
    //   reset:rate:{email}    -> "1"     (limita pedir códigos seguidos, 15 min)
    private static final String RESET_CODE_PREFIX = "reset:code:";
    private static final String RESET_TOKEN_PREFIX = "reset:token:";
    private static final String RESET_RATE_PREFIX = "reset:rate:";
    private static final int RESET_CODE_LENGTH = 8;
    private static final int RESET_CODE_EXPIRATION_MINUTES = 15;
    private static final int RESET_TOKEN_EXPIRATION_MINUTES = 10;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw ApiException.badRequest("El email ya está registrado");
        }
        
        User user = new User();
        user.setFullName(request.getFullName());
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setVerified(false);
        
        userRepository.save(user);
        
        String otp = otpService.generateOtp(user.getEmail());
        otpEmailService.sendOtpEmail(user.getEmail(), otp);
        
        return new RegisterResponse(
                "Usuario creado. Por favor verifica tu cuenta con el código enviado a tu email.",
                user.getId(),
                user.getEmail()
        );
    }
    
    @Transactional
    public AuthResponse verifyOtp(VerifyOtpRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
        
        if (user.isVerified()) {
            throw ApiException.badRequest("La cuenta ya está verificada");
        }
        
        if (!otpService.validateOtp(request.getEmail(), request.getOtp())) {
            int remaining = otpService.getRemainingAttempts(request.getEmail());
            throw ApiException.badRequest("Código inválido. Intentos restantes: " + remaining);
        }
        
        user.setVerified(true);
        user.setVerifiedAt(LocalDateTime.now());
        userRepository.save(user);
        
        String token = jwtUtils.generateToken(user.getEmail());
        
        return new AuthResponse(token, "Bearer", user.getId(), user.getEmail(), user.getFullName());
    }
    
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BadCredentialsException("Credenciales inválidas"));
        
        if (!user.isVerified()) {
            throw ApiException.unauthorized("Por favor verifica tu cuenta primero. Solicita un nuevo código OTP.");
        }
        
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword())
        );
        
        String token = jwtUtils.generateToken(user.getEmail());
        
        return new AuthResponse(token, "Bearer", user.getId(), user.getEmail(), user.getFullName());
    }
    
    public void resendOtp(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.notFound("Usuario no encontrado"));
        
        if (user.isVerified()) {
            throw ApiException.badRequest("La cuenta ya está verificada");
        }
        
        if (!otpService.canRequestOtp(email)) {
            throw ApiException.badRequest("Ya solicitaste un código. Espera un momento e intenta de nuevo.");
        }
        
        String otp = otpService.generateOtp(email);
        otpEmailService.sendOtpEmail(email, otp);
    }
    
    public PasswordResetResponse requestPasswordReset(String email) {
        String genericMessage = "Si el email está registrado y verificado, recibirás un código de recuperación";
        User user = userRepository.findByEmail(email).orElse(null);

        // Misma respuesta exista o no el usuario: no revelamos qué emails están registrados.
        if (user == null || !user.isVerified()) {
            return new PasswordResetResponse(genericMessage, true);
        }

        String rateKey = RESET_RATE_PREFIX + email;
        if (Boolean.TRUE.equals(redisTemplate.hasKey(rateKey))) {
            Long ttl = redisTemplate.getExpire(rateKey, TimeUnit.MINUTES);
            return new PasswordResetResponse(
                    "Ya solicitaste un código de recuperación. Espera " + ttl + " minutos e intenta de nuevo.",
                    false);
        }

        String code = generateResetCode();
        redisTemplate.opsForValue().set(RESET_CODE_PREFIX + code, email, RESET_CODE_EXPIRATION_MINUTES, TimeUnit.MINUTES);
        redisTemplate.opsForValue().set(rateKey, "1", RESET_CODE_EXPIRATION_MINUTES, TimeUnit.MINUTES);
        otpEmailService.sendPasswordResetEmail(email, code);

        return new PasswordResetResponse(genericMessage, true);
    }

    /** Paso 2: canjea el código del correo (un solo uso) por un resetToken. */
    public PasswordResetResponse verifyResetCode(String code) {
        String email = redisTemplate.opsForValue().getAndDelete(RESET_CODE_PREFIX + code);
        if (email == null) {
            return new PasswordResetResponse("Código inválido o expirado", false);
        }

        String resetToken = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(RESET_TOKEN_PREFIX + resetToken, email, RESET_TOKEN_EXPIRATION_MINUTES, TimeUnit.MINUTES);
        return new PasswordResetResponse("Código verificado correctamente", true, resetToken);
    }

    /** Paso 3: cambia la contraseña. El resetToken se consume: no se puede reutilizar. */
    @Transactional
    public PasswordResetResponse resetPassword(String resetToken, String newPassword) {
        String email = redisTemplate.opsForValue().getAndDelete(RESET_TOKEN_PREFIX + resetToken);
        if (email == null) {
            return new PasswordResetResponse("Token inválido o expirado", false);
        }

        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            return new PasswordResetResponse("Token inválido o expirado", false);
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        redisTemplate.delete(RESET_RATE_PREFIX + email);

        log.info("Contraseña reestablecida para usuario id={}", user.getId());
        return new PasswordResetResponse("Contraseña actualizada correctamente", true);
    }

    private String generateResetCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < RESET_CODE_LENGTH; i++) {
            sb.append(chars.charAt(SECURE_RANDOM.nextInt(chars.length())));
        }
        return sb.toString();
    }
}
