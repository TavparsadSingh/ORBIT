package com.orbit.backend;

import com.orbit.backend.model.ClusterTargetEntity;
import com.orbit.backend.model.ProjectEntity;
import com.orbit.backend.model.ProjectMembershipEntity;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.ClusterTargetRepository;
import com.orbit.backend.repository.ProjectMembershipRepository;
import com.orbit.backend.repository.ProjectRepository;
import com.orbit.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Integration test for ClusterTargetRepository with ProjectMembership support. */
@DataJpaTest
class ClusterTargetRepositoryTest {

    @Autowired ClusterTargetRepository targetRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMembershipRepository membershipRepository;
    @Autowired UserRepository userRepository;

    @Test
    void targetsAreProjectScopedAndNamesAreUniqueWithinProject() {
        UUID projectA = UUID.randomUUID();
        UUID projectB = UUID.randomUUID();
        projectRepository.save(new ProjectEntity(projectA, "project-a-" + projectA, "test"));
        projectRepository.save(new ProjectEntity(projectB, "project-b-" + projectB, "test"));

        targetRepository.save(new ClusterTargetEntity(UUID.randomUUID(), projectA, "local-kind",
                "kind-orbit-cluster", "local-kind", "[\"orbit-demo\"]", false));
        targetRepository.save(new ClusterTargetEntity(UUID.randomUUID(), projectB, "local-kind",
                "kind-orbit-cluster", "local-kind", "[\"other\"]", false));

        List<ClusterTargetEntity> targetsA = targetRepository.findByProjectIdOrderByNameAsc(projectA);
        List<ClusterTargetEntity> targetsB = targetRepository.findByProjectIdOrderByNameAsc(projectB);
        assertEquals(1, targetsA.size());
        assertEquals(1, targetsB.size());
        assertEquals(projectA, targetsA.getFirst().getProjectId());
        assertEquals(projectB, targetsB.getFirst().getProjectId());
        assertEquals(1, targetRepository.countByProjectId(projectA));
    }

    @Test
    void membershipUsesCompositeProjectUserIdentity() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        projectRepository.save(new ProjectEntity(projectId, "membership-" + projectId, "test"));
        userRepository.save(new UserEntity(userId, "member-" + userId, "hash", "OPERATOR", false));

        membershipRepository.save(new ProjectMembershipEntity(projectId, userId, "PROJECT_ADMIN"));

        assertEquals(1, membershipRepository.findByIdProjectIdAndIdUserId(projectId, userId).size());
        assertEquals(1, membershipRepository.findByIdProjectId(projectId).size());
        assertEquals(1, membershipRepository.findByIdUserId(userId).size());
        assertEquals(1, membershipRepository.countByProjectIdAndRole(projectId, "PROJECT_ADMIN"));
    }
}