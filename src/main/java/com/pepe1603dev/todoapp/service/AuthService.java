package com.pepe1603dev.todoapp.service;

import com.pepe1603dev.todoapp.dto.*;
import com.pepe1603dev.todoapp.entity.User;
import com.pepe1603dev.todoapp.exception.ApiException;
import com.pepe1603dev.todoapp.repository.UserRepository;
import com.pepe1603dev.todoapp.security.JwtUtils;
import com.pepe1603dev.todoapp.security.TokenRevocationService;
import com.pepe1603dev.todoapp.service.otp.OtpEmailService;
import com.pepe1603dev.todoapp.service.otp.OtpService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.dao.DataIntegrityViolationException;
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
    private final OtpService otpService;
    private final OtpEmailService otpEmailService;
    private final RedisTemplate<String, String> redisTemplate;
    private final TokenRevocationService tokenRevocationService;

    @org.springframework.beans.factory.annotation.Value("${app.jwt.max-session-hours:8}")
    private long maxSessionHours;

    @org.springframework.beans.factory.annotation.Value("${app.jwt.max-refreshes:3}")
    private int maxRefreshes;
    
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
    
    private static final String REGISTER_MESSAGE =
            "Si el email es válido, recibirás un código de verificación para activar tu cuenta.";
    private static final String OTP_FAIL_MESSAGE = "Código inválido o expirado";

    // Hash de relleno: comprobarlo cuando el usuario no existe iguala el tiempo de respuesta.
    private String dummyHash;

    // Sin @Transactional a propósito: hay que poder capturar el choque de unicidad sin dejar la transacción rota.
    public RegisterResponse register(RegisterRequest request) {
        // Antes de mirar si el email existe: así el error y el tiempo no dependen de la cuenta.
        checkPasswordBytes(request.getPassword());
        String hash = passwordEncoder.encode(request.getPassword());
        User existing = userRepository.findByEmail(request.getEmail()).orElse(null);

        if (existing != null) {
            // Cuenta verificada: misma respuesta que si fuera nueva, sin tocar nada (no se revela quién está registrado).
            // Cuenta pendiente: el último registro manda. Así la persona que controla el correo (la única que
            // recibe el código) fija la contraseña, y quien registró antes ese email sin ser su dueño no se
            // queda con ella. El código nuevo reemplaza al anterior (no se puede combinar con la contraseña vieja).
            if (!existing.isVerified()) {
                existing.setFullName(request.getFullName());
                existing.setPassword(hash);
                userRepository.save(existing);
                otpEmailService.sendOtpEmail(request.getEmail(), otpService.generateOtp(request.getEmail()));
            }
            return new RegisterResponse(REGISTER_MESSAGE, request.getEmail());
        }

        User user = new User();
        user.setFullName(request.getFullName());
        user.setEmail(request.getEmail());
        user.setPassword(hash);
        user.setVerified(false);

        try {
            userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            // Otro registro del mismo email ganó la carrera: ese ya envió su código. Misma respuesta de siempre.
            return new RegisterResponse(REGISTER_MESSAGE, request.getEmail());
        }

        String otp = otpService.generateOtp(user.getEmail());
        otpEmailService.sendOtpEmail(user.getEmail(), otp);

        return new RegisterResponse(REGISTER_MESSAGE, request.getEmail());
    }

    @Transactional
    public AuthResponse verifyOtp(VerifyOtpRequest request) {
        User user = userRepository.findByEmail(request.getEmail()).orElse(null);

        // Usuario inexistente, ya verificado u OTP incorrecto: mismo error.
        if (user == null || user.isVerified() || !otpService.validateOtp(request.getEmail(), request.getOtp())) {
            throw ApiException.badRequest(OTP_FAIL_MESSAGE);
        }

        user.setVerified(true);
        user.setVerifiedAt(LocalDateTime.now());
        userRepository.save(user);

        String token = jwtUtils.generateToken(user.getEmail());
        otpEmailService.sendWelcome(user.getEmail(), user.getFullName());

        return new AuthResponse(token, "Bearer", user.getId(), user.getEmail(), user.getFullName());
    }

    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail()).orElse(null);

        // La contraseña se comprueba SIEMPRE y primero: email desconocido y contraseña errónea
        // dan el mismo error y tardan lo mismo.
        String hash = user != null ? user.getPassword() : dummyHash();
        boolean passwordOk = passwordEncoder.matches(request.getPassword(), hash);
        if (user == null || !passwordOk) {
            throw new BadCredentialsException("Credenciales inválidas");
        }

        // Solo quien conoce la contraseña llega aquí, así que este aviso no filtra información a terceros.
        if (!user.isVerified()) {
            throw ApiException.unauthorized("Por favor verifica tu cuenta primero. Solicita un nuevo código OTP.");
        }

        String token = jwtUtils.generateToken(user.getEmail());
        otpEmailService.sendLoginNotice(user.getEmail(), user.getFullName());

        return new AuthResponse(token, "Bearer", user.getId(), user.getEmail(), user.getFullName());
    }

    public void resendOtp(String email) {
        User user = userRepository.findByEmail(email).orElse(null);

        // Sin error si el email no existe, ya está verificado o ya hay un código vivo: no se revela nada.
        if (user == null || user.isVerified() || !otpService.canRequestOtp(email)) {
            return;
        }

        otpEmailService.sendOtpEmail(email, otpService.generateOtp(email));
    }

    /** Renueva el token antes de que venza. Respeta la duración máxima de sesión y revoca el token anterior. */
    public AuthResponse refresh(io.jsonwebtoken.Claims claims) {
        String email = claims.getSubject();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.unauthorized("Sesión inválida. Inicia sesión de nuevo."));

        long authTime = jwtUtils.getAuthTime(claims);
        long ageSeconds = java.time.Instant.now().getEpochSecond() - authTime;
        if (ageSeconds > maxSessionHours * 3600) {
            throw ApiException.unauthorized("La sesión alcanzó su duración máxima. Inicia sesión de nuevo.");
        }

        int refreshCount = jwtUtils.getRefreshCount(claims);
        if (refreshCount >= maxRefreshes) {
            throw ApiException.unauthorized("La sesión alcanzó su límite de renovaciones. Inicia sesión de nuevo.");
        }

        tokenRevocationService.revoke(claims); // el token anterior deja de valer
        String token = jwtUtils.generateToken(email, authTime, refreshCount + 1);
        return new AuthResponse(token, "Bearer", user.getId(), user.getEmail(), user.getFullName());
    }

    /** BCrypt solo admite 72 bytes: más de eso falla (500) en vez de dar un error claro. */
    private void checkPasswordBytes(String password) {
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("La contraseña es demasiado larga (máximo 72 bytes).");
        }
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("relleno-para-igualar-tiempos");
        }
        return dummyHash;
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
            // Ya hay un código vivo: misma respuesta que siempre, para no distinguir cuentas verificadas.
            return new PasswordResetResponse(genericMessage, true);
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
        checkPasswordBytes(newPassword); // antes de gastar el token de un solo uso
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
        tokenRevocationService.revokeAllFor(email); // los JWT anteriores (posiblemente robados) dejan de valer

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
