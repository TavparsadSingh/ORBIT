package com.orbit.backend;

import com.orbit.backend.auth.AuthService;
import com.orbit.backend.auth.JwtService;
import com.orbit.backend.dto.AuthDto;
import com.orbit.backend.model.ActionEntity;
import com.orbit.backend.model.ApprovalEntity;
import com.orbit.backend.model.IncidentEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ActionRepository;
import com.orbit.backend.repository.ApprovalRepository;
import com.orbit.backend.repository.IncidentRepository;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.UserRepository;
import com.orbit.backend.service.DataInitializer;
import com.orbit.backend.model.ProjectMembershipEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ActionRepository actionRepository;

    @Autowired
    private ApprovalRepository approvalRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectMembershipRepository membershipRepository;

    @BeforeEach
    void setUp() {
        userRepository.findByUsername("test-operator").ifPresent(userRepository::delete);
        userRepository.findByUsername("test-operator-rotated").ifPresent(userRepository::delete);
        userRepository.findByUsername("test-viewer").ifPresent(userRepository::delete);
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                "test-operator",
                passwordEncoder.encode("test-password"),
                "OPERATOR",
                true
        );
        userRepository.save(user);
    }

    private Cookie rotatedSessionFor(UserEntity user) {
        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getRole(), false);
        return new Cookie(JwtService.COOKIE_NAME, token);
    }

    @Test
    void unauthenticatedRequestIsRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void viewerRoleCannotApproveOrRejectActions() throws Exception {
        UserEntity viewer = new UserEntity(
                UUID.randomUUID(),
                "test-viewer",
                passwordEncoder.encode("viewer-password"),
                "VIEWER",
                false
        );
        userRepository.save(viewer);

        IncidentEntity incident = new IncidentEntity(
                UUID.randomUUID(),
                "INC-TEST-VIEWER",
                DataInitializer.DEFAULT_PROJECT_ID,
                UUID.randomUUID(),
                "OPERATOR",
                "CrashLoopBackOff",
                "role authorization test",
                "PENDING_APPROVAL"
        );
        incidentRepository.save(incident);

        ActionEntity action = new ActionEntity(
                UUID.randomUUID(),
                incident.getId(),
                null,
                "RESTART",
                incident.getServiceId(),
                "{}",
                "role authorization test",
                "MEDIUM",
                true,
                "PENDING_APPROVAL",
                "PASSED",
                "allow-listed",
                "healthy"
        );
        actionRepository.save(action);

        ApprovalEntity approval = new ApprovalEntity(UUID.randomUUID(), action.getId(), incident.getId());
        approvalRepository.save(approval);

        Cookie session = rotatedSessionFor(viewer);
        String approvalRef = "app-" + approval.getId();

        mockMvc.perform(post("/api/v1/approvals/" + approvalRef + "/approve")
                        .cookie(session)
                        .contentType("application/json")
                        .content("{\"comment\":\"viewer attempt\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PROJECT_ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/approvals/" + approvalRef + "/reject")
                        .cookie(session)
                        .contentType("application/json")
                        .content("{\"comment\":\"viewer attempt\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PROJECT_ACCESS_DENIED"));

        approvalRepository.delete(approval);
        actionRepository.delete(action);
        incidentRepository.delete(incident);
        userRepository.delete(viewer);
    }

    @Test
    void executingUnapprovedActionIsForbidden() throws Exception {
        UserEntity operator = userRepository.findByUsername("test-operator").orElseThrow();
        operator.setMustChangeCredentials(false);
        userRepository.save(operator);

        IncidentEntity incident = new IncidentEntity(
                UUID.randomUUID(),
                "INC-TEST-UNAPPROVED",
                DataInitializer.DEFAULT_PROJECT_ID,
                UUID.randomUUID(),
                "OPERATOR",
                "CrashLoopBackOff",
                "unapproved execution test",
                "PENDING_APPROVAL"
        );
        incidentRepository.save(incident);
        if (membershipRepository.findByIdProjectIdAndIdUserId(
                DataInitializer.DEFAULT_PROJECT_ID, operator.getId()).isEmpty()) {
            membershipRepository.save(new ProjectMembershipEntity(
                    DataInitializer.DEFAULT_PROJECT_ID, operator.getId(), "OPERATOR"));
        }

        ActionEntity action = new ActionEntity(
                UUID.randomUUID(),
                incident.getId(),
                null,
                "RESTART",
                incident.getServiceId(),
                "{}",
                "unapproved execution test",
                "MEDIUM",
                true,
                "PENDING_APPROVAL",
                "PASSED",
                "allow-listed",
                "healthy"
        );
        actionRepository.save(action);

        Cookie session = rotatedSessionFor(operator);
        String actionRef = "action-" + action.getId();

        mockMvc.perform(post("/api/v1/actions/" + actionRef + "/execute").cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APPROVAL_REQUIRED"));

        actionRepository.delete(action);
        incidentRepository.delete(incident);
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

    @Test
    void unrotatedDefaultSessionIsBlockedFromOperationalEndpoints() throws Exception {
        UserEntity user = userRepository.findByUsername("test-operator").orElseThrow();
        assertTrue(user.isMustChangeCredentials());
        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getRole(), true);
        Cookie session = new Cookie(JwtService.COOKIE_NAME, token);

        mockMvc.perform(get("/api/v1/projects").cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CREDENTIALS_ROTATION_REQUIRED"));

        // Rotation endpoints stay reachable so the operator can actually rotate.
        mockMvc.perform(get("/api/v1/auth/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.mustChangeCredentials").value(true));

        // After rotation the same operator can reach operational endpoints.
        AuthDto.ChangeCredentialsRequest rotate = new AuthDto.ChangeCredentialsRequest(
                "test-password",
                "test-operator-rotated",
                "new-strong-password"
        );
        AuthDto.LoginResponse rotated = authService.changeCredentials(user, rotate, new MockHttpServletResponse());
        Cookie rotatedSession = new Cookie(JwtService.COOKIE_NAME, rotated.getToken());

        mockMvc.perform(get("/api/v1/projects").cookie(rotatedSession))
                .andExpect(status().isOk());
    }
}
