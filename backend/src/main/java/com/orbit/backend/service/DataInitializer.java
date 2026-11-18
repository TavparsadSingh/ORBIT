package com.orbit.backend.service;

import com.orbit.backend.model.*;
import com.orbit.backend.repository.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
public class DataInitializer implements ApplicationRunner {

    public static final UUID DEFAULT_PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID ORDERS_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    public static final UUID PAYMENTS_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000020");
    public static final UUID INVENTORY_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000030");

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ServiceRepository serviceRepository;
    private final DeploymentRepository deploymentRepository;
    private final PasswordEncoder passwordEncoder;
    private final ClusterRuntimeService clusterRuntimeService;

    public DataInitializer(
            UserRepository userRepository,
            ProjectRepository projectRepository,
            ServiceRepository serviceRepository,
            DeploymentRepository deploymentRepository,
            PasswordEncoder passwordEncoder,
            ClusterRuntimeService clusterRuntimeService) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.serviceRepository = serviceRepository;
        this.deploymentRepository = deploymentRepository;
        this.passwordEncoder = passwordEncoder;
        this.clusterRuntimeService = clusterRuntimeService;
    }

    @Override
    public void run(ApplicationArguments args) {
        // 1. Seed Operator User
        if (userRepository.findByUsername("operator").isEmpty()) {
            UserEntity operator = new UserEntity(
                    UUID.randomUUID(),
                    "operator",
                    passwordEncoder.encode("orbit"),
                    "OPERATOR",
                    true // Must change credentials on first login!
            );
            userRepository.save(operator);
        }

        // 2. Seed Default Project
        if (projectRepository.count() == 0) {
            ProjectEntity defaultProject = new ProjectEntity(
                    DEFAULT_PROJECT_ID,
                    "Production Services",
                    "Primary production cluster services for e-commerce workflow."
            );
            projectRepository.save(defaultProject);
        }

        // 3. Seed Microservices & provision in ClusterRuntimeService
        if (serviceRepository.count() == 0) {
            seedService(ORDERS_SERVICE_ID, DEFAULT_PROJECT_ID, "orders", "orbit-demo", "orders-deployment", "Deployment", "registry.orbit.internal/orders:v2.4", 2);
            seedService(PAYMENTS_SERVICE_ID, DEFAULT_PROJECT_ID, "payments", "orbit-demo", "payments-deployment", "Deployment", "registry.orbit.internal/payments:v1.8", 3);
            seedService(INVENTORY_SERVICE_ID, DEFAULT_PROJECT_ID, "inventory", "orbit-demo", "inventory-deployment", "Deployment", "registry.orbit.internal/inventory:v3.1", 2);
        } else {
            // Re-register existing services in cluster simulator
            for (ServiceEntity s : serviceRepository.findAll()) {
                clusterRuntimeService.registerWorkload(
                        s.getId().toString(),
                        s.getName(),
                        s.getNamespace(),
                        "registry.orbit.internal/" + s.getName() + ":v1.0",
                        2
                );
            }
        }
    }

    private void seedService(UUID id, UUID projectId, String name, String namespace, String workload, String kind, String image, int replicas) {
        ServiceEntity service = new ServiceEntity(id, projectId, name, namespace, workload, kind, "HEALTHY");
        serviceRepository.save(service);

        DeploymentEntity deployment = new DeploymentEntity(
                UUID.randomUUID(),
                id,
                1,
                null,
                image,
                replicas,
                replicas
        );
        deploymentRepository.save(deployment);

        clusterRuntimeService.registerWorkload(
                id.toString(),
                name,
                namespace,
                image,
                replicas
        );
    }
}
