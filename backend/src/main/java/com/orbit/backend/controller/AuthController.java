package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.auth.AuthService;
import com.orbit.backend.dto.AuthDto;
import com.orbit.backend.model.UserEntity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDto.LoginResponse> login(@RequestBody AuthDto.LoginRequest req, HttpServletResponse response) {
        AuthDto.LoginResponse res = authService.login(req, response);
        return ResponseEntity.ok(res);
    }

    @PostMapping("/change-credentials")
    public ResponseEntity<AuthDto.LoginResponse> changeCredentials(
            @RequestBody AuthDto.ChangeCredentialsRequest req,
            HttpServletRequest request,
            HttpServletResponse response) {
        UserEntity currentUser = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        AuthDto.LoginResponse res = authService.changeCredentials(currentUser, req, response);
        return ResponseEntity.ok(res);
    }

    @GetMapping("/me")
    public ResponseEntity<AuthDto.LoginResponse> getMe(HttpServletRequest request) {
        UserEntity currentUser = (UserEntity) request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        AuthDto.UserDto userDto = new AuthDto.UserDto(currentUser.getId().toString(), currentUser.getUsername(), currentUser.getRole());
        AuthDto.SessionDto sessionDto = new AuthDto.SessionDto(true, currentUser.isMustChangeCredentials());
        return ResponseEntity.ok(new AuthDto.LoginResponse(userDto, sessionDto, null));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(HttpServletResponse response) {
        authService.logout(response);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }
}
