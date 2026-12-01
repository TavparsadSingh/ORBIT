package com.orbit.backend.controller;

import com.orbit.backend.auth.AuthInterceptor;
import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.ProjectEntity;
import com.orbit.backend.model.ProjectMembershipEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.UserRepository;
import com.orbit.backend.service.ProjectAuthorizationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProjectControllerTest {

    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final ProjectMembershipRepository membershipRepository = mock(ProjectMembershipRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final ProjectController controller = new ProjectController(
            projectRepository, membershipRepository, userRepository, authorization);

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void creatingProjectAlsoCreatesCreatorProjectAdminMembership() {
        UserEntity creator = loginAs("creator", "OPERATOR");
        when(projectRepository.findByName("new-project")).thenReturn(Optional.empty());
        when(projectRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var response = controller.createProject(new ProjectController.CreateProjectRequest("new-project", "test"));

        assertEquals(201, response.getStatusCode().value());
        verify(membershipRepository).save(argThat(membership ->
                membership.getId().getUserId().equals(creator.getId())
                        && "PROJECT_ADMIN".equals(membership.getRole())));
    }

    @Test
    void nonAdminProjectListUsesOnlyMemberships() {
        UserEntity member = loginAs("member", "OPERATOR");
        UUID projectId = UUID.randomUUID();
        ProjectMembershipEntity membership = new ProjectMembershipEntity(projectId, member.getId(), "VIEWER");
        when(membershipRepository.findByIdUserId(member.getId())).thenReturn(List.of(membership));
        when(authorization.isGlobalAdmin(member)).thenReturn(false);
        when(projectRepository.findAllById(any())).thenReturn(List.of(
                new ProjectEntity(projectId, "member-project", "test")));

        var response = controller.listProjects();

        assertEquals(1, response.getBody().getProjects().size());
        verify(projectRepository, never()).findAll();
    }

    @Test
    void onlyGlobalAdminMayGrantProjectAdmin() {
        UserEntity actor = loginAs("project-admin", "OPERATOR");
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(authorization.isGlobalAdmin(actor)).thenReturn(false);
        UserEntity target = new UserEntity(userId, "target", "hash", "OPERATOR", false);
        when(userRepository.findById(userId)).thenReturn(Optional.of(target));

        ApiException ex = assertThrows(ApiException.class, () -> controller.grantMember(
                projectId.toString(), userId.toString(), new ProjectController.MembershipRequest("PROJECT_ADMIN")));

        assertEquals("ROLE_NOT_AUTHORIZED", ex.getCode());
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void projectAdminMayGrantOperator() {
        UserEntity actor = loginAs("project-admin", "OPERATOR");
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(authorization.isGlobalAdmin(actor)).thenReturn(false);
        UserEntity target = new UserEntity(userId, "target", "hash", "VIEWER", false);
        when(userRepository.findById(userId)).thenReturn(Optional.of(target));
        when(membershipRepository.findByIdProjectIdAndIdUserId(projectId, userId)).thenReturn(Optional.empty());

        var response = controller.grantMember(projectId.toString(), userId.toString(),
                new ProjectController.MembershipRequest("OPERATOR"));

        assertEquals(200, response.getStatusCode().value());
        assertEquals("OPERATOR", response.getBody().role());
    }

    @Test
    void lastProjectAdminCannotBeRemoved() {
        loginAs("project-admin", "OPERATOR");
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        ProjectMembershipEntity membership =
                new ProjectMembershipEntity(projectId, userId, "PROJECT_ADMIN");
        when(membershipRepository.findByIdProjectIdAndIdUserId(projectId, userId))
                .thenReturn(Optional.of(membership));
        when(membershipRepository.countByIdProjectIdAndRole(projectId, "PROJECT_ADMIN")).thenReturn(1L);

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.removeMember(projectId.toString(), userId.toString()));

        assertEquals("LAST_PROJECT_ADMIN", ex.getCode());
        verify(membershipRepository, never()).delete(any());
    }

    private UserEntity loginAs(String username, String role) {
        UserEntity user = new UserEntity(UUID.randomUUID(), username, "hash", role, false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthInterceptor.CURRENT_USER_ATTR, user);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return user;
    }
}
