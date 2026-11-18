package com.orbit.backend.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    public static final String COOKIE_NAME = "ORBIT_TOKEN";

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(
            @Value("${orbit.jwt.secret:}") String secret,
            @Value("${orbit.jwt.expiration-ms:86400000}") long expirationMs) {
        // Fail closed: JWT_SECRET must be explicitly set with minimum 32 characters.
        // No insecure empty/default fallback.
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT secret is not configured. Set orbit.jwt.secret (min 32 chars) in environment.");
        }
        if (secret.length() < 32) {
            throw new IllegalStateException("JWT secret is too short: " + secret.length() + " chars. Minimum 32 characters required for HS256 security.");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(UUID userId, String username, String role, boolean mustChangeCredentials) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .subject(userId.toString())
                .claim("username", username)
                .claim("role", role)
                .claim("mustChangeCredentials", mustChangeCredentials)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key)
                .compact();
    }

    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public void addTokenCookie(HttpServletResponse response, String token) {
        Cookie cookie = new Cookie(COOKIE_NAME, token);
        cookie.setHttpOnly(true);
        cookie.setPath("/");
        cookie.setMaxAge((int) (expirationMs / 1000));
        // SameSite cookie support
        response.addHeader("Set-Cookie", String.format("%s=%s; Path=/; Max-Age=%d; HttpOnly; SameSite=Lax",
                COOKIE_NAME, token, (int) (expirationMs / 1000)));
    }

    public void clearTokenCookie(HttpServletResponse response) {
        response.addHeader("Set-Cookie", String.format("%s=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax", COOKIE_NAME));
    }

    public String extractToken(HttpServletRequest request) {
        // 1. Check Bearer Authorization header
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }

        // 2. Check HttpOnly cookie
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (COOKIE_NAME.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
