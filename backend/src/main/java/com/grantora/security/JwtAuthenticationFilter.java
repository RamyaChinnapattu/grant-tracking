package com.grantora.security;

import com.grantora.entity.User;
import com.grantora.repository.UserRepository;
import com.grantora.service.JwtService;

import io.jsonwebtoken.JwtException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

        private static final Logger logger = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

        private final JwtService jwtService;
        private final UserRepository userRepository;

        public JwtAuthenticationFilter(
                        JwtService jwtService,
                        UserRepository userRepository) {

                this.jwtService = jwtService;
                this.userRepository = userRepository;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
                if (HttpMethod.OPTIONS.matches(request.getMethod())) {
                        return true;
                }
                String path = request.getServletPath();
                return path != null && (path.equals("/api/auth/login")
                                || path.equals("/api/auth/register")
                                || path.startsWith("/api/auth/"));
        }

        @Override
        protected void doFilterInternal(
                        HttpServletRequest request,
                        HttpServletResponse response,
                        FilterChain filterChain)
                        throws ServletException, IOException {

                String authHeader = request.getHeader("Authorization");

                if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                        filterChain.doFilter(request, response);
                        return;
                }

                String token = authHeader.substring(7).trim();
                if (token.isEmpty()) {
                        filterChain.doFilter(request, response);
                        return;
                }

                try {
                        String email = jwtService.extractEmail(token);

                        if (SecurityContextHolder.getContext()
                                        .getAuthentication() == null) {

                                User user = userRepository.findByEmail(email)
                                                .orElse(null);

                                if (user != null
                                                && user.getRole() != null
                                                && Boolean.TRUE.equals(user.getActive())
                                                && jwtService.isTokenValid(token, email)) {

                                        List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
                                        authorities.add(new SimpleGrantedAuthority(
                                                        "ROLE_" + user.getRole().name()));
                                        if (user.getRole() == com.grantora.entity.Role.OFFICER
                                                        && user.getOfficerLevel() != null
                                                        && !user.getOfficerLevel().isBlank()) {
                                                authorities.add(new SimpleGrantedAuthority(
                                                                "LEVEL_" + user.getOfficerLevel().trim()
                                                                                .toUpperCase(java.util.Locale.ROOT)));
                                        }

                                        var authentication = new UsernamePasswordAuthenticationToken(
                                                        user.getEmail(),
                                                        null,
                                                        authorities);

                                        SecurityContextHolder.getContext()
                                                        .setAuthentication(authentication);
                                }
                        }

                } catch (JwtException | IllegalArgumentException ex) {
                        logger.debug("Rejected invalid or expired JWT for {}: {}",
                                        request.getServletPath(), ex.getMessage());
                        SecurityContextHolder.clearContext();
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        response.setContentType("application/json");
                        response.getWriter().write(
                                        "{\"error\":\"Invalid or expired JWT token\",\"message\":\"Invalid or expired JWT token\"}");
                        return;
                }

                filterChain.doFilter(request, response);
        }
}
