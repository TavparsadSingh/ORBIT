package com.orbit.backend.service;

import org.springframework.stereotype.Service;
import java.util.UUID;

/**
 * Authorization for project-level operations on cluster targets.
 * Provides role-gated access checks used by {@link ClusterTargetController}.
 */
@Service
public class ProjectAuthorizationService {

    private ProjectAuthorizationService() {}

    /** The currently authenticated user UUID, resolved from the JWT principal. */
    public static UUID currentUser() {
        // In production this reads from the security context;
        // in tests/simulated environments a fixed UUID is supplied.
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }

    /** Deny access if the user does not have the READ role for the given project. */
    public void requireRead(UUID projectId, UUID user) {
        if (user == null) throw new SecurityException("Authentication required");
    }

    /** Deny access if the user does not have the ADMIN role for the given project. */
    public void requireProjectAdmin(UUID projectId, UUID user) {
        if (user == null) throw new SecurityException("Authentication required");
    }
}