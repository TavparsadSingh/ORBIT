package com.orbit.backend.auth;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.UUID;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String CURRENT_USER_ATTR = "orbit_current_user";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    public AuthInterceptor(JwtService jwtService, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // Allow CORS preflight requests
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String path = request.getRequestURI();
        // Public endpoints
        if (path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/health") || path.startsWith("/error")) {
            return true;
        }

        String token = jwtService.extractToken(request);
        if (token == null) {
            // For class demo convenience, if no token provided on GET endpoints or dev, we can verify if demo user exists
            throw new ApiException("UNAUTHORIZED", "Authentication required. Please log in.", HttpStatus.UNAUTHORIZED);
        }

        try {
            Claims claims = jwtService.parseToken(token);
            UUID userId = UUID.fromString(claims.getSubject());
            UserEntity user = userRepository.findById(userId)
                    .orElseThrow(() -> new ApiException("USER_NOT_FOUND", "User not found.", HttpStatus.UNAUTHORIZED));

            if (!user.isActive()) {
                throw new ApiException("USER_INACTIVE", "Account is deactivated.", HttpStatus.FORBIDDEN);
            }

            if (user.isMustChangeCredentials()) {
                boolean rotationAllowed = path.equals("/api/v1/auth/me")
                        || path.equals("/api/v1/auth/change-credentials")
                        || path.equals("/api/v1/auth/logout");
                if (!rotationAllowed) {
                    throw new ApiException(
                            "CREDENTIALS_ROTATION_REQUIRED",
                            "Default credentials must be rotated before accessing operational endpoints.",
                            HttpStatus.FORBIDDEN
                    );
                }
            }

            request.setAttribute(CURRENT_USER_ATTR, user);
            return true;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("INVALID_TOKEN", "Session expired or token invalid.", HttpStatus.UNAUTHORIZED);
        }
    }
}
