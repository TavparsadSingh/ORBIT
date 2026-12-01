package com.orbit.backend.dto;

import java.util.List;
import java.util.Map;
import com.orbit.backend.service.ServiceHealthSnapshot;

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
        private Integer cpuPercent;
        private Integer memoryUsageMb;
        private Integer memoryLimitMb;
        private Integer restartCount;
        private Integer readyReplicas;
        private Integer desiredReplicas;
        private String source;
        private String observedAt;
        private boolean stale;
        private String reason;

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

        public ServiceSummaryDto(String id, String name, String namespace, ServiceHealthSnapshot health) {
            this(id, name, namespace, health.status());
            this.cpuPercent = health.cpuPercent();
            this.memoryUsageMb = health.memoryUsageMb();
            this.memoryLimitMb = health.memoryLimitMb();
            this.restartCount = health.restartCount();
            this.readyReplicas = health.readyReplicas();
            this.desiredReplicas = health.desiredReplicas();
            this.source = health.source();
            this.observedAt = health.observedAt() == null ? null : health.observedAt().toString();
            this.stale = health.stale();
            this.reason = health.reason();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getNamespace() { return namespace; }
        public void setNamespace(String namespace) { this.namespace = namespace; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Integer getCpuPercent() { return cpuPercent; }
        public void setCpuPercent(Integer cpuPercent) { this.cpuPercent = cpuPercent; }
        public Integer getMemoryUsageMb() { return memoryUsageMb; }
        public void setMemoryUsageMb(Integer memoryUsageMb) { this.memoryUsageMb = memoryUsageMb; }
        public Integer getMemoryLimitMb() { return memoryLimitMb; }
        public void setMemoryLimitMb(Integer memoryLimitMb) { this.memoryLimitMb = memoryLimitMb; }
        public Integer getRestartCount() { return restartCount; }
        public void setRestartCount(Integer restartCount) { this.restartCount = restartCount; }
        public Integer getReadyReplicas() { return readyReplicas; }
        public void setReadyReplicas(Integer readyReplicas) { this.readyReplicas = readyReplicas; }
        public Integer getDesiredReplicas() { return desiredReplicas; }
        public void setDesiredReplicas(Integer desiredReplicas) { this.desiredReplicas = desiredReplicas; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public String getObservedAt() { return observedAt; }
        public void setObservedAt(String observedAt) { this.observedAt = observedAt; }
        public boolean isStale() { return stale; }
        public void setStale(boolean stale) { this.stale = stale; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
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
        private Integer replicas;
        private Integer availableReplicas;
        private String updatedAt;

        public DeploymentInfoDto() {}
        public DeploymentInfoDto(String name, String image, int revision, Integer previousRevision, Integer replicas, Integer availableReplicas, String updatedAt) {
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
        public Integer getReplicas() { return replicas; }
        public void setReplicas(Integer replicas) { this.replicas = replicas; }
        public Integer getAvailableReplicas() { return availableReplicas; }
        public void setAvailableReplicas(Integer availableReplicas) { this.availableReplicas = availableReplicas; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
    }

    public static class ServiceHealthDto {
        private Integer readyReplicas;
        private Integer restartsLastHour;
        private String lastScannedAt;

        public ServiceHealthDto() {}
        public ServiceHealthDto(Integer readyReplicas, Integer restartsLastHour, String lastScannedAt) {
            this.readyReplicas = readyReplicas;
            this.restartsLastHour = restartsLastHour;
            this.lastScannedAt = lastScannedAt;
        }

        public Integer getReadyReplicas() { return readyReplicas; }
        public void setReadyReplicas(Integer readyReplicas) { this.readyReplicas = readyReplicas; }
        public Integer getRestartsLastHour() { return restartsLastHour; }
        public void setRestartsLastHour(Integer restartsLastHour) { this.restartsLastHour = restartsLastHour; }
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
        private String targetId;
        private String namespace;
        private String workloadName;
        private String workloadKind = "Deployment";
        private Map<String, String> selector;
        private String image;
        private int replicas = 1;

        public RegisterServiceRequest() {}
        public RegisterServiceRequest(String name, String targetId, String namespace, String workloadName, String workloadKind, Map<String, String> selector, String image, int replicas) {
            this.name = name;
            this.targetId = targetId;
            this.namespace = namespace;
            this.workloadName = workloadName;
            this.workloadKind = workloadKind;
            this.selector = selector;
            this.image = image;
            this.replicas = replicas;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getTargetId() { return targetId; }
        public void setTargetId(String targetId) { this.targetId = targetId; }
        public String getNamespace() { return namespace; }
        public void setNamespace(String namespace) { this.namespace = namespace; }
        public String getWorkloadName() { return workloadName; }
        public void setWorkloadName(String workloadName) { this.workloadName = workloadName; }
        public String getWorkloadKind() { return workloadKind; }
        public void setWorkloadKind(String workloadKind) { this.workloadKind = workloadKind; }
        public Map<String, String> getSelector() { return selector; }
        public void setSelector(Map<String, String> selector) { this.selector = selector; }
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
