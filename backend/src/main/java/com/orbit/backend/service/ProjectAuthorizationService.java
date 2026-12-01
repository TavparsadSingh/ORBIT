package com.orbit.backend.service;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ProjectMembershipEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Project-scoped authorization. Global ADMIN/ADMINISTRATOR bypasses membership;
 * everyone else must have an explicit ProjectMembership row for the project.
 */
@Service
public class ProjectAuthorizationService {

    public static final String VIEWER = "VIEWER";
    public static final String OPERATOR = "OPERATOR";
    public static final String PROJECT_ADMIN = "PROJECT_ADMIN";
    private static final Set<String> MEMBERSHIP_ROLES = Set.of(VIEWER, OPERATOR, PROJECT_ADMIN);

    private final ProjectRepository projectRepository;
    private final ProjectMembershipRepository membershipRepository;

    public ProjectAuthorizationService(ProjectRepository projectRepository,
                                       ProjectMembershipRepository membershipRepository) {
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
    }

    public static UserEntity currentUser() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) return null;
        HttpServletRequest request = servletAttributes.getRequest();
        Object value = request.getAttribute(AuthInterceptor.CURRENT_USER_ATTR);
        return value instanceof UserEntity user ? user : null;
    }

    public boolean isGlobalAdmin(UserEntity user) {
        if (user == null || user.getRole() == null) return false;
        String role = user.getRole().trim().toUpperCase(Locale.ROOT);
        return role.equals("ADMIN") || role.equals("ADMINISTRATOR");
    }

    public boolean canRead(UUID projectId, UserEntity user) {
        if (user == null || projectId == null) return false;
        if (isGlobalAdmin(user)) return true;
        return membershipRepository.findByIdProjectIdAndIdUserId(projectId, user.getId()).isPresent();
    }

    public boolean canOperate(UUID projectId, UserEntity user) {
        if (user == null || projectId == null) return false;
        if (isGlobalAdmin(user)) return true;
        Optional<ProjectMembershipEntity> membership =
                membershipRepository.findByIdProjectIdAndIdUserId(projectId, user.getId());
        return membership.isPresent()
                && (OPERATOR.equals(membership.get().getRole()) || PROJECT_ADMIN.equals(membership.get().getRole()));
    }

    public void requireRead(UUID projectId, UserEntity user) {
        requireAuthenticated(user);
        requireProjectExists(projectId);
        if (!canRead(projectId, user)) denied();
    }

    public void requireOperational(UUID projectId, UserEntity user) {
        requireAuthenticated(user);
        requireProjectExists(projectId);
        if (!canOperate(projectId, user)) denied();
    }

    public void requireProjectAdmin(UUID projectId, UserEntity user) {
        requireAuthenticated(user);
        requireProjectExists(projectId);
        if (isGlobalAdmin(user)) return;
        ProjectMembershipEntity membership = membershipRepository
                .findByIdProjectIdAndIdUserId(projectId, user.getId())
                .orElseThrow(this::deniedException);
        if (!PROJECT_ADMIN.equals(membership.getRole())) denied();
    }

    public void requireAuthenticated(UserEntity user) {
        if (user == null) {
            throw new ApiException("UNAUTHORIZED", "Authentication required.", HttpStatus.UNAUTHORIZED);
        }
    }

    public void requireProjectExists(UUID projectId) {
        if (projectId == null || !projectRepository.existsById(projectId)) {
            throw new ApiException("PROJECT_NOT_FOUND", "Project not found.", HttpStatus.NOT_FOUND);
        }
    }

    public static String requireMembershipRole(String role) {
        if (role == null) throw invalidRole();
        String normalized = role.trim().toUpperCase(Locale.ROOT);
        if (!MEMBERSHIP_ROLES.contains(normalized)) throw invalidRole();
        return normalized;
    }

    public static boolean validMembershipRole(String role) {
        return role != null && MEMBERSHIP_ROLES.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    private void denied() {
        throw deniedException();
    }

    private ApiException deniedException() {
        return new ApiException("PROJECT_ACCESS_DENIED",
                "You do not have access to this project.", HttpStatus.FORBIDDEN);
    }

    private static ApiException invalidRole() {
        return new ApiException("INVALID_PARAMETERS",
                "Membership role must be VIEWER, OPERATOR, or PROJECT_ADMIN.", HttpStatus.BAD_REQUEST);
    }
}
