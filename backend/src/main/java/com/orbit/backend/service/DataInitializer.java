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

    private static final String DEMO_NAMESPACE = "orbit-demo";

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ServiceRepository serviceRepository;
    private final DeploymentRepository deploymentRepository;
    private final PasswordEncoder passwordEncoder;
    private final ClusterRuntime clusterRuntime;

    public DataInitializer(
            UserRepository userRepository,
            ProjectRepository projectRepository,
            ServiceRepository serviceRepository,
            DeploymentRepository deploymentRepository,
            PasswordEncoder passwordEncoder,
            ClusterRuntime clusterRuntime) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.serviceRepository = serviceRepository;
        this.deploymentRepository = deploymentRepository;
        this.passwordEncoder = passwordEncoder;
        this.clusterRuntime = clusterRuntime;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedOperator();
        seedDefaultProject();

        if (serviceRepository.count() == 0) {
            seedService(ORDERS_SERVICE_ID, "orders-service", "orbit/orders-service:v1.0.0", 2);
            seedService(PAYMENTS_SERVICE_ID, "payments-service", "orbit/payments-service:v1.0.0", 2);
            seedService(INVENTORY_SERVICE_ID, "inventory-service", "orbit/inventory-service:v1.0.0", 2);
        }

        alignSeededWorkloadIdentity();
        registerAllWorkloads();
    }

    private void seedOperator() {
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
    }

    private void seedDefaultProject() {
        if (projectRepository.count() == 0) {
            ProjectEntity defaultProject = new ProjectEntity(
                    DEFAULT_PROJECT_ID,
                    "Production Services",
                    "Primary production cluster services for e-commerce workflow."
            );
            projectRepository.save(defaultProject);
        }
    }

    private void seedService(UUID id, String workloadName, String image, int replicas) {
        ServiceEntity service = new ServiceEntity(
                id, DEFAULT_PROJECT_ID, workloadName, DEMO_NAMESPACE, workloadName, "Deployment", "HEALTHY");
        serviceRepository.save(service);

        DeploymentEntity deployment = new DeploymentEntity(
                UUID.randomUUID(), id, 1, null, image, replicas, replicas);
        deploymentRepository.save(deployment);
    }

    /**
     * Repairs the pre-upgrade demo rows ("orders" / "orders-deployment") so the
     * control plane targets the same Kubernetes objects the manifests create.
     */
    private void alignSeededWorkloadIdentity() {
        alignSeededService(ORDERS_SERVICE_ID, "orders-service");
        alignSeededService(PAYMENTS_SERVICE_ID, "payments-service");
        alignSeededService(INVENTORY_SERVICE_ID, "inventory-service");
    }

    private void alignSeededService(UUID id, String canonicalWorkloadName) {
        serviceRepository.findById(id).ifPresent(service -> {
            boolean changed = false;
            if (!canonicalWorkloadName.equals(service.getName())) {
                service.setName(canonicalWorkloadName);
                changed = true;
            }
            if (!canonicalWorkloadName.equals(service.getWorkloadName())) {
                service.setWorkloadName(canonicalWorkloadName);
                changed = true;
            }
            if (!DEMO_NAMESPACE.equals(service.getNamespace())) {
                service.setNamespace(DEMO_NAMESPACE);
                changed = true;
            }
            if (changed) {
                service.setUpdatedAt(LocalDateTime.now());
                serviceRepository.save(service);
            }
        });
    }

    private void registerAllWorkloads() {
        for (ServiceEntity service : serviceRepository.findAll()) {
            DeploymentEntity deployment = deploymentRepository
                    .findTopByServiceIdOrderByRevisionDesc(service.getId())
                    .orElse(null);

            String image = (deployment != null)
                    ? deployment.getImage()
                    : "orbit/" + service.getName() + ":v1.0.0";
            int replicas = (deployment != null) ? Math.max(1, deployment.getReplicas()) : 1;
            String workloadName = (service.getWorkloadName() != null && !service.getWorkloadName().isBlank())
                    ? service.getWorkloadName()
                    : service.getName();

            clusterRuntime.registerWorkload(
                    service.getId().toString(),
                    service.getName(),
                    workloadName,
                    service.getNamespace(),
                    image,
                    replicas
            );
        }
    }
}
