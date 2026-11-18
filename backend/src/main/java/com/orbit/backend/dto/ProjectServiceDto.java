package com.orbit.backend.dto;

import java.util.List;

public class ProjectServiceDto {

    public static class ProjectDto {
        private String id;
        private String name;

        public ProjectDto() {}
        public ProjectDto(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    public static class ProjectListResponse {
        private List<ProjectDto> projects;

        public ProjectListResponse() {}
        public ProjectListResponse(List<ProjectDto> projects) {
            this.projects = projects;
        }

        public List<ProjectDto> getProjects() { return projects; }
        public void setProjects(List<ProjectDto> projects) { this.projects = projects; }
    }

    public static class ServiceSummaryDto {
        private String id;
        private String name;
        private String namespace;
        private String status;
        private int cpuPercent;
        private int memoryUsageMb;
        private int memoryLimitMb;
        private int restartCount;
        private int readyReplicas;
        private int desiredReplicas;

        public ServiceSummaryDto() {}
        public ServiceSummaryDto(String id, String name, String namespace, String status) {
            this.id = id;
            this.name = name;
            this.namespace = namespace;
            this.status = status;
        }

        public ServiceSummaryDto(String id, String name, String namespace, String status,
                                 int cpuPercent, int memoryUsageMb, int memoryLimitMb,
                                 int restartCount, int readyReplicas, int desiredReplicas) {
            this(id, name, namespace, status);
            this.cpuPercent = cpuPercent;
            this.memoryUsageMb = memoryUsageMb;
            this.memoryLimitMb = memoryLimitMb;
            this.restartCount = restartCount;
            this.readyReplicas = readyReplicas;
            this.desiredReplicas = desiredReplicas;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getNamespace() { return namespace; }
        public void setNamespace(String namespace) { this.namespace = namespace; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public int getCpuPercent() { return cpuPercent; }
        public void setCpuPercent(int cpuPercent) { this.cpuPercent = cpuPercent; }
        public int getMemoryUsageMb() { return memoryUsageMb; }
        public void setMemoryUsageMb(int memoryUsageMb) { this.memoryUsageMb = memoryUsageMb; }
        public int getMemoryLimitMb() { return memoryLimitMb; }
        public void setMemoryLimitMb(int memoryLimitMb) { this.memoryLimitMb = memoryLimitMb; }
        public int getRestartCount() { return restartCount; }
        public void setRestartCount(int restartCount) { this.restartCount = restartCount; }
        public int getReadyReplicas() { return readyReplicas; }
        public void setReadyReplicas(int readyReplicas) { this.readyReplicas = readyReplicas; }
        public int getDesiredReplicas() { return desiredReplicas; }
        public void setDesiredReplicas(int desiredReplicas) { this.desiredReplicas = desiredReplicas; }
    }

    public static class ServiceListResponse {
        private List<ServiceSummaryDto> services;

        public ServiceListResponse() {}
        public ServiceListResponse(List<ServiceSummaryDto> services) {
            this.services = services;
        }

        public List<ServiceSummaryDto> getServices() { return services; }
        public void setServices(List<ServiceSummaryDto> services) { this.services = services; }
    }

    public static class DeploymentInfoDto {
        private String name;
        private String image;
        private int revision;
        private Integer previousRevision;
        private int replicas;
        private int availableReplicas;
        private String updatedAt;

        public DeploymentInfoDto() {}
        public DeploymentInfoDto(String name, String image, int revision, Integer previousRevision, int replicas, int availableReplicas, String updatedAt) {
            this.name = name;
            this.image = image;
            this.revision = revision;
            this.previousRevision = previousRevision;
            this.replicas = replicas;
            this.availableReplicas = availableReplicas;
            this.updatedAt = updatedAt;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getImage() { return image; }
        public void setImage(String image) { this.image = image; }
        public int getRevision() { return revision; }
        public void setRevision(int revision) { this.revision = revision; }
        public Integer getPreviousRevision() { return previousRevision; }
        public void setPreviousRevision(Integer previousRevision) { this.previousRevision = previousRevision; }
        public int getReplicas() { return replicas; }
        public void setReplicas(int replicas) { this.replicas = replicas; }
        public int getAvailableReplicas() { return availableReplicas; }
        public void setAvailableReplicas(int availableReplicas) { this.availableReplicas = availableReplicas; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
    }

    public static class ServiceHealthDto {
        private int readyReplicas;
        private int restartsLastHour;
        private String lastScannedAt;

        public ServiceHealthDto() {}
        public ServiceHealthDto(int readyReplicas, int restartsLastHour, String lastScannedAt) {
            this.readyReplicas = readyReplicas;
            this.restartsLastHour = restartsLastHour;
            this.lastScannedAt = lastScannedAt;
        }

        public int getReadyReplicas() { return readyReplicas; }
        public void setReadyReplicas(int readyReplicas) { this.readyReplicas = readyReplicas; }
        public int getRestartsLastHour() { return restartsLastHour; }
        public void setRestartsLastHour(int restartsLastHour) { this.restartsLastHour = restartsLastHour; }
        public String getLastScannedAt() { return lastScannedAt; }
        public void setLastScannedAt(String lastScannedAt) { this.lastScannedAt = lastScannedAt; }
    }

    public static class ServiceDetailsDto extends ServiceSummaryDto {
        private String projectId;
        private String workload;
        private DeploymentInfoDto deployment;
        private ServiceHealthDto health;

        public ServiceDetailsDto() {}
        public ServiceDetailsDto(String id, String name, String namespace, String status, String projectId, String workload, DeploymentInfoDto deployment, ServiceHealthDto health) {
            super(id, name, namespace, status);
            this.projectId = projectId;
            this.workload = workload;
            this.deployment = deployment;
            this.health = health;
        }

        public String getProjectId() { return projectId; }
        public void setProjectId(String projectId) { this.projectId = projectId; }
        public String getWorkload() { return workload; }
        public void setWorkload(String workload) { this.workload = workload; }
        public DeploymentInfoDto getDeployment() { return deployment; }
        public void setDeployment(DeploymentInfoDto deployment) { this.deployment = deployment; }
        public ServiceHealthDto getHealth() { return health; }
        public void setHealth(ServiceHealthDto health) { this.health = health; }
    }

    public static class RegisterServiceRequest {
        private String name;
        private String namespace;
        private String image;
        private int replicas = 1;

        public RegisterServiceRequest() {}
        public RegisterServiceRequest(String name, String namespace, String image, int replicas) {
            this.name = name;
            this.namespace = namespace;
            this.image = image;
            this.replicas = replicas;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getNamespace() { return namespace; }
        public void setNamespace(String namespace) { this.namespace = namespace; }
        public String getImage() { return image; }
        public void setImage(String image) { this.image = image; }
        public int getReplicas() { return replicas; }
        public void setReplicas(int replicas) { this.replicas = replicas; }
    }

    public static class InjectFaultRequest {
        private String faultType;

        public InjectFaultRequest() {}
        public InjectFaultRequest(String faultType) {
            this.faultType = faultType;
        }

        public String getFaultType() { return faultType; }
        public void setFaultType(String faultType) { this.faultType = faultType; }
    }
}
