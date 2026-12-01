package com.orbit.backend.service;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ProjectMembershipEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProjectAuthorizationServiceTest {

    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final ProjectMembershipRepository membershipRepository = mock(ProjectMembershipRepository.class);
    private final ProjectAuthorizationService service =
            new ProjectAuthorizationService(projectRepository, membershipRepository);

    private final UUID projectId = UUID.randomUUID();
    private final UserEntity operator = new UserEntity(UUID.randomUUID(), "operator", "hash", "OPERATOR", false);
    private final UserEntity viewer = new UserEntity(UUID.randomUUID(), "viewer", "hash", "VIEWER", false);

    @Test
    void globalAdminBypassesMembershipForAllOperations() {
        UserEntity admin = new UserEntity(UUID.randomUUID(), "admin", "hash", "ADMIN", false);
        when(projectRepository.existsById(projectId)).thenReturn(true);

        assertDoesNotThrow(() -> service.requireRead(projectId, admin));
        assertDoesNotThrow(() -> service.requireOperational(projectId, admin));
        assertDoesNotThrow(() -> service.requireProjectAdmin(projectId, admin));
        verifyNoInteractions(membershipRepository);
    }

    @Test
    void viewerCanReadButCannotOperateOrAdminister() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(membershipRepository.findByIdProjectIdAndIdUserId(projectId, viewer.getId()))
                .thenReturn(Optional.of(new ProjectMembershipEntity(projectId, viewer.getId(), "VIEWER")));

        assertDoesNotThrow(() -> service.requireRead(projectId, viewer));
        ApiException operational = assertThrows(ApiException.class,
                () -> service.requireOperational(projectId, viewer));
        assertEquals("PROJECT_ACCESS_DENIED", operational.getCode());
        assertEquals(403, operational.getStatus().value());
        assertThrows(ApiException.class, () -> service.requireProjectAdmin(projectId, viewer));
    }

    @Test
    void operatorCanOperateButCannotAdministerProject() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(membershipRepository.findByIdProjectIdAndIdUserId(projectId, operator.getId()))
                .thenReturn(Optional.of(new ProjectMembershipEntity(projectId, operator.getId(), "OPERATOR")));

        assertDoesNotThrow(() -> service.requireOperational(projectId, operator));
        assertThrows(ApiException.class, () -> service.requireProjectAdmin(projectId, operator));
    }

    @Test
    void nonMemberIsDeniedBeforeAnyCrossProjectAccess() {
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(membershipRepository.findByIdProjectIdAndIdUserId(projectId, operator.getId()))
                .thenReturn(Optional.empty());

        ApiException denied = assertThrows(ApiException.class,
                () -> service.requireRead(projectId, operator));
        assertEquals("PROJECT_ACCESS_DENIED", denied.getCode());
    }

    @Test
    void missingPrincipalIsUnauthorizedAndMissingProjectIsNotFound() {
        ApiException unauthorized = assertThrows(ApiException.class,
                () -> service.requireRead(projectId, null));
        assertEquals("UNAUTHORIZED", unauthorized.getCode());
        assertEquals(401, unauthorized.getStatus().value());

        when(projectRepository.existsById(projectId)).thenReturn(false);
        ApiException missing = assertThrows(ApiException.class,
                () -> service.requireRead(projectId, operator));
        assertEquals("PROJECT_NOT_FOUND", missing.getCode());
        assertEquals(404, missing.getStatus().value());
    }

    @Test
    void membershipRoleGrammarRejectsUnknownRoles() {
        assertEquals("PROJECT_ADMIN", ProjectAuthorizationService.requireMembershipRole(" project_admin "));
        assertThrows(ApiException.class, () -> ProjectAuthorizationService.requireMembershipRole("OWNER"));
    }
}
