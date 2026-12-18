package com.technopartner.todo_app.security;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import com.technopartner.todo_app.exception.ApiException;

import lombok.RequiredArgsConstructor;

/**
 * Limitador de intentos con ventana fija en Redis: clave rl:{key} con TTL.
 * shortcut: ventana fija (permite una ráfaga doble en el cambio de ventana), pasar a bucket si hace falta.
 */
@Service
@RequiredArgsConstructor
public class RateLimiter {

    private static final String PREFIX = "rl:";

    private final RedisTemplate<String, String> redisTemplate;

    /** Cuenta un intento. Lanza 429 si se supera {@code max} dentro de la ventana. */
    public void hit(String key, int max, Duration window) {
        String redisKey = PREFIX + key;
        Long count = redisTemplate.opsForValue().increment(redisKey);
        Long ttl = redisTemplate.getExpire(redisKey, TimeUnit.SECONDS);
        // Si la clave quedó sin TTL (caída entre INCR y EXPIRE) se vuelve a fijar, para que nunca sea permanente.
        if (count != null && (count == 1 || ttl == null || ttl < 0)) {
            redisTemplate.expire(redisKey, window);
            ttl = window.toSeconds();
        }
        if (count != null && count > max) {
            long minutes = Math.max(1, (ttl == null ? window.toSeconds() : ttl) / 60);
            throw ApiException.tooManyRequests("Demasiados intentos. Intenta de nuevo en " + minutes + " min.");
        }
    }

    /** Borra el contador (por ejemplo tras un login correcto). */
    public void reset(String key) {
        redisTemplate.delete(PREFIX + key);
    }
}
