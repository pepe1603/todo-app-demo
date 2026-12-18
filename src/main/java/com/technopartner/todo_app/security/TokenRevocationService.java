package com.technopartner.todo_app.security;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;

/**
 * Invalida JWT antes de que caduquen. Claves Redis (siempre con TTL):
 *   jwt:revoked:{jti}        -> token concreto cerrado con logout
 *   jwt:valid-after:{email}  -> segundo epoch; los tokens emitidos antes ya no valen (cambio de contraseña)
 */
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    private static final String REVOKED_PREFIX = "jwt:revoked:";
    private static final String VALID_AFTER_PREFIX = "jwt:valid-after:";

    private final RedisTemplate<String, String> redisTemplate;

    @Value("${app.jwt.expiration}")
    private long jwtExpirationMs;

    /** Logout: el token deja de valer hasta su caducidad natural (después Redis lo olvida). */
    public void revoke(Claims claims) {
        long remainingMs = claims.getExpiration().getTime() - System.currentTimeMillis();
        if (claims.getId() != null && remainingMs > 0) {
            redisTemplate.opsForValue().set(REVOKED_PREFIX + claims.getId(), "1", remainingMs, TimeUnit.MILLISECONDS);
        }
    }

    /** Cambio de contraseña: todos los tokens emitidos hasta ahora dejan de valer. */
    public void revokeAllFor(String email) {
        redisTemplate.opsForValue().set(VALID_AFTER_PREFIX + email,
                String.valueOf(Instant.now().getEpochSecond()), jwtExpirationMs, TimeUnit.MILLISECONDS);
    }

    public boolean isRevoked(Claims claims) {
        if (claims.getId() != null && Boolean.TRUE.equals(redisTemplate.hasKey(REVOKED_PREFIX + claims.getId()))) {
            return true;
        }
        String validAfter = redisTemplate.opsForValue().get(VALID_AFTER_PREFIX + claims.getSubject());
        // iat tiene precisión de segundos: un token emitido en el mismo segundo del cambio se acepta.
        return validAfter != null && claims.getIssuedAt() != null
                && claims.getIssuedAt().toInstant().getEpochSecond() < Long.parseLong(validAfter);
    }
}
