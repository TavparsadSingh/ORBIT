package com.orbit.backend.service;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Seeds only the legacy local demo and rehydrates durable target/service records.
 * Disabled or unvalidated targets never enter the runtime registry, so their
 * services remain UNKNOWN and cannot execute.
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    public static final UUID DEFAULT_PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID ORDERS_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    public static final UUID PAYMENTS_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000020");
    public static final UUID INVENTORY_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000030");

    private static final String DEMO_NAMESPACE = "orbit-demo";
    private static final String LEGACY_TARGET_NAME = "local-kind";
    private static final String LEGACY_CONTEXT = "kind-orbit-cluster";
    private static final String LEGACY_CREDENTIAL_REF = "local-kind";

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ServiceRepository serviceRepository;
    private final DeploymentRepository deploymentRepository;
    private final ClusterTargetRepository targetRepository;
    private final ProjectMembershipRepository membershipRepository;
    private final PasswordEncoder passwordEncoder;
    private final ClusterRuntime clusterRuntime;
    private final ClusterTargetService targetService;
    private final KubeconfigResolver kubeconfigResolver;

    public DataInitializer(
            UserRepository userRepository,
            ProjectRepository projectRepository,
            ServiceRepository serviceRepository,
            DeploymentRepository deploymentRepository,
            ClusterTargetRepository targetRepository,
            ProjectMembershipRepository membershipRepository,
            PasswordEncoder passwordEncoder,
            ClusterRuntime clusterRuntime,
            ClusterTargetService targetService,
            KubeconfigResolver kubeconfigResolver) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.serviceRepository = serviceRepository;
        this.deploymentRepository = deploymentRepository;
        this.targetRepository = targetRepository;
        this.membershipRepository = membershipRepository;
        this.passwordEncoder = passwordEncoder;
        this.clusterRuntime = clusterRuntime;
        this.targetService = targetService;
        this.kubeconfigResolver = kubeconfigResolver;
    }

    @Override
    public void run(ApplicationArguments args) {
        UserEntity operator = seedOperator();
        boolean createdProject = seedDefaultProject();
        ClusterTargetEntity legacyTarget = ensureLegacyTarget(DEFAULT_PROJECT_ID);

        if (serviceRepository.count() == 0 && legacyTarget != null) {
            seedService(ORDERS_SERVICE_ID, "orders-service", legacyTarget);
            seedService(PAYMENTS_SERVICE_ID, "payments-service", legacyTarget);
            seedService(INVENTORY_SERVICE_ID, "inventory-service", legacyTarget);
        }

        if (createdProject) {
            ensureMembership(DEFAULT_PROJECT_ID, operator, ProjectAuthorizationService.PROJECT_ADMIN);
        }
        repairLegacyIdentity();
        rehydrateTargets();
    }

    private UserEntity seedOperator() {
        Optional<UserEntity> existing = userRepository.findByUsername("operator");
        if (existing.isPresent()) return existing.get();
        UserEntity operator = new UserEntity(
                UUID.randomUUID(),
                "operator",
                passwordEncoder.encode("orbit"),
                "OPERATOR",
                true
        );
        return userRepository.save(operator);
    }

    private boolean seedDefaultProject() {
        if (projectRepository.count() == 0) {
            projectRepository.save(new ProjectEntity(
                    DEFAULT_PROJECT_ID,
                    "Production Services",
                    "Primary production cluster services for e-commerce workflow."
            ));
            return true;
        }
        return false;
    }

    private ClusterTargetEntity ensureLegacyTarget(UUID projectId) {
        if (!projectRepository.existsById(projectId)) return null;
        List<ClusterTargetEntity> existing = targetRepository.findByProjectIdOrderByNameAsc(projectId);
        if (!existing.isEmpty()) return existing.get(0);
        ClusterTargetEntity target = new ClusterTargetEntity(
                legacyTargetId(projectId), projectId, LEGACY_TARGET_NAME, LEGACY_CONTEXT,
                LEGACY_CREDENTIAL_REF, targetService.serializeNamespaces(List.of(DEMO_NAMESPACE)), false);
        return targetRepository.save(target);
    }

    private void seedService(UUID id, String workloadName, ClusterTargetEntity target) {
        String selector = "{\"app\":\"" + workloadName + "\"}";
        ServiceEntity service = new ServiceEntity(
                id, DEFAULT_PROJECT_ID, target.getId(), workloadName, DEMO_NAMESPACE,
                workloadName, "Deployment", selector, "UNKNOWN");
        serviceRepository.save(service);
    }

    private void ensureMembership(UUID projectId, UserEntity user, String role) {
        if (membershipRepository.findByIdProjectIdAndIdUserId(projectId, user.getId()).isPresent()) return;
        membershipRepository.save(new ProjectMembershipEntity(projectId, user.getId(), role));
    }

    /** Repairs pre-upgrade rows without inventing live evidence. */
    private void repairLegacyIdentity() {
        for (ServiceEntity service : serviceRepository.findAll()) {
            boolean changed = false;
            ClusterTargetEntity target = service.getClusterTargetId() == null
                    ? null
                    : targetRepository.findByIdAndProjectId(
                            service.getClusterTargetId(), service.getProjectId()).orElse(null);
            if (target == null) {
                if (!"UNKNOWN".equals(service.getStatus())) {
                    service.setStatus("UNKNOWN");
                    service.setUpdatedAt(LocalDateTime.now());
                    serviceRepository.save(service);
                }
                continue;
            }
            if (service.getSelectorJson() == null || service.getSelectorJson().isBlank()) {
                String selector = "{}";
                try {
                    if (ClusterTargetService.requireWorkloadName(service.getWorkloadName()) != null) {
                        selector = "{\"app\":\"" + service.getWorkloadName() + "\"}";
                    }
                } catch (ApiException ignored) {
                    // Invalid legacy workload name: keep an empty selector; admin must repair.
                }
                service.setSelectorJson(selector);
                changed = true;
            }
            if (!"UNKNOWN".equals(service.getStatus())) {
                service.setStatus("UNKNOWN");
                changed = true;
            }
            if (changed) {
                service.setUpdatedAt(LocalDateTime.now());
                serviceRepository.save(service);
            }
        }
    }

    /**
     * Registers only enabled targets whose credential file, context, and auth
     * plugin pass validation. Disabled or invalid targets stay UNKNOWN.
     */
    private void rehydrateTargets() {
        for (ClusterTargetEntity target : targetRepository.findAll()) {
            if (!target.isEnabled()) continue;
            try {
                kubeconfigResolver.validate(target.getCredentialRef(), target.getContextName());
            } catch (RuntimeException e) {
                log.warn("[DataInitializer] Target '{}' is enabled but not resolvable; services stay UNKNOWN.",
                        target.getName());
                continue;
            }
            List<String> namespaces;
            try {
                namespaces = targetService.parseNamespaces(target.getAllowedNamespacesJson());
            } catch (RuntimeException e) {
                log.warn("[DataInitializer] Target '{}' has invalid namespace configuration.", target.getName());
                continue;
            }
            for (ServiceEntity service : serviceRepository.findByClusterTargetId(target.getId())) {
                if (!target.getProjectId().equals(service.getProjectId())) {
                    service.setStatus("UNKNOWN");
                    service.setUpdatedAt(LocalDateTime.now());
                    serviceRepository.save(service);
                    log.warn("[DataInitializer] Service '{}' has a cross-project target reference; it stays UNKNOWN.",
                            service.getName());
                    continue;
                }
                try {
                    Map<String, String> selector = targetService.parseSelector(service.getSelectorJson());
                    ClusterRuntime.WorkloadRegistration registration =
                            new ClusterRuntime.WorkloadRegistration(
                                    service.getId().toString(), service.getName(), target.getId().toString(),
                                    target.getContextName(), target.getCredentialRef(), Set.copyOf(namespaces),
                                    service.getNamespace(), "Deployment", service.getWorkloadName(),
                                    selector, null, 0);
                    clusterRuntime.registerWorkload(registration);
                } catch (RuntimeException e) {
                    log.warn("[DataInitializer] Service '{}' could not be rehydrated.", service.getName());
                }
            }
        }
    }

    /** UUID format used by V5's deterministic legacy target backfill. */
    public static UUID legacyTargetId(UUID projectId) {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            String hash = HexFormat.of().formatHex(
                    md5.digest(("orbit-v5-legacy-target:" + projectId).getBytes(StandardCharsets.UTF_8)));
            return UUID.fromString(hash.substring(0, 8) + "-" + hash.substring(8, 12) + "-"
                    + hash.substring(12, 16) + "-" + hash.substring(16, 20) + "-" + hash.substring(20, 32));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to derive the legacy target id", e);
        }
    }
}
