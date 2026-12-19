package com.technopartner.todo_app.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtUtils {
    
    private final String jwtSecret;
    private final long jwtExpiration;
    
    public JwtUtils(
            @Value("${app.jwt.secret}") String jwtSecret,
            @Value("${app.jwt.expiration}") long jwtExpiration) {
        this.jwtSecret = jwtSecret;
        this.jwtExpiration = jwtExpiration;
    }
    
    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(jwtSecret.getBytes());
    }
    
    public String generateToken(String email) {
        return generateToken(email, Instant.now().getEpochSecond());
    }

    /**
     * authTime = momento del login original (epoch en segundos). Se conserva al renovar el token,
     * así la sesión tiene una duración máxima aunque se renueve una y otra vez.
     */
    public String generateToken(String email, long authTime) {
        return generateToken(email, authTime, 0);
    }

    /** refreshCount = renovaciones ya hechas en esta sesión; viaja en el token y por eso cuenta en todas las ventanas. */
    public String generateToken(String email, long authTime, int refreshCount) {
        return Jwts.builder()
                .id(java.util.UUID.randomUUID().toString()) // jti: permite revocar este token concreto
                .subject(email)
                .claim("auth_time", authTime)
                .claim("refresh_count", refreshCount)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + jwtExpiration))
                .signWith(getSigningKey())
                .compact();
    }

    public int getRefreshCount(io.jsonwebtoken.Claims claims) {
        return claims.get("refresh_count") instanceof Number n ? n.intValue() : 0;
    }

    /** Momento del login original; en tokens antiguos sin el claim se usa la fecha de emisión. */
    public long getAuthTime(io.jsonwebtoken.Claims claims) {
        Object value = claims.get("auth_time");
        if (value instanceof Number n) {
            return n.longValue();
        }
        return claims.getIssuedAt().toInstant().getEpochSecond();
    }

    /** Verifica firma y caducidad y devuelve los claims; lanza JwtException si el token no es válido. */
    public io.jsonwebtoken.Claims parse(String token) {
        return Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();
    }

    public String getEmailFromToken(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }
    
    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}