package com.orbit.backend;

import com.orbit.backend.auth.AuthService;
import com.orbit.backend.auth.JwtService;
import com.orbit.backend.dto.AuthDto;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class AuthControllerTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        userRepository.findByUsername("test-operator").ifPresent(userRepository::delete);
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                "test-operator",
                passwordEncoder.encode("test-password"),
                "OPERATOR",
                true
        );
        userRepository.save(user);
    }

    @Test
    void loginWithValidCredentialsIssuesJwt() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthDto.LoginRequest req = new AuthDto.LoginRequest("test-operator", "test-password");
        AuthDto.LoginResponse res = authService.login(req, response);

        assertNotNull(res.getToken());
        assertTrue(res.getSession().isAuthenticated());
        assertTrue(res.getSession().isMustChangeCredentials());
        assertEquals("test-operator", res.getUser().getUsername());
        assertNotNull(response.getHeader("Set-Cookie"));
    }

    @Test
    void changeCredentialsUpdatesPasswordAndRemovesRotationFlag() {
        UserEntity user = userRepository.findByUsername("test-operator").orElseThrow();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthDto.ChangeCredentialsRequest req = new AuthDto.ChangeCredentialsRequest(
                "test-password",
                "test-operator-rotated",
                "new-strong-password"
        );

        AuthDto.LoginResponse res = authService.changeCredentials(user, req, response);
        assertFalse(res.getSession().isMustChangeCredentials());
        assertEquals("test-operator-rotated", res.getUser().getUsername());

        UserEntity updated = userRepository.findByUsername("test-operator-rotated").orElseThrow();
        assertFalse(updated.isMustChangeCredentials());
        assertTrue(passwordEncoder.matches("new-strong-password", updated.getPasswordHash()));
    }
}
