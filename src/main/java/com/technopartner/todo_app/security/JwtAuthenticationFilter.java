package com.technopartner.todo_app.security;

import com.technopartner.todo_app.entity.User;
import com.technopartner.todo_app.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Slf4j
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    
    private final JwtUtils jwtUtils;
    private final UserRepository userRepository;
    private final TokenRevocationService tokenRevocationService;
    
    public JwtAuthenticationFilter(JwtUtils jwtUtils, UserRepository userRepository,
            TokenRevocationService tokenRevocationService) {
        this.jwtUtils = jwtUtils;
        this.userRepository = userRepository;
        this.tokenRevocationService = tokenRevocationService;
    }
    
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        
        final String authHeader = request.getHeader("Authorization");
        
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }
        
        final String token = authHeader.substring(7);
        
        try {
            io.jsonwebtoken.Claims claims = jwtUtils.parse(token);
            String userEmail = claims.getSubject();

            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null
                    && !tokenRevocationService.isRevoked(claims)) {
                User user = userRepository.findByEmail(userEmail)
                        .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado"));

                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        user, null, user.getAuthorities());
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        } catch (io.jsonwebtoken.JwtException | IllegalArgumentException e) {
            // Token mal formado, firmado con otra clave o caducado: es normal, no se registra el token.
            log.debug("JWT rechazado: {}", e.getClass().getSimpleName());
        } catch (Exception e) {
            log.warn("Error inesperado al autenticar con JWT: {}", e.toString());
        }
        
        filterChain.doFilter(request, response);
    }
}