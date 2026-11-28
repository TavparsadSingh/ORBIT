package com.orbit.backend.service;

import java.time.Instant;

/**
 * Represents a health snapshot of a service deployment.
 * Captures runtime state (replicas, readiness, resources) along with
 * provenance (source, timestamp, staleness) for 3-valued post-action
 * verification (SRS §14): SUCCESS, FAILED or INCONCLUSIVE.
 */
public class ServiceHealthSnapshot {

    private final String source;
    private final Instant observedAt;
    private final boolean stale;
    private final String reason;
    private final Integer cpuPercent;
    private final Integer memoryUsageMb;
    private final Integer memoryLimitMb;
    private final Integer restartCount;
    private final Integer readyReplicas;
    private final Integer desiredReplicas;
    private final String status;

    private ServiceHealthSnapshot(Builder builder) {
        this.source = builder.source;
        this.observedAt = builder.observedAt;
        this.stale = builder.stale;
        this.reason = builder.reason;
        this.cpuPercent = builder.cpuPercent;
        this.memoryUsageMb = builder.memoryUsageMb;
        this.memoryLimitMb = builder.memoryLimitMb;
        this.restartCount = builder.restartCount;
        this.readyReplicas = builder.readyReplicas;
        this.desiredReplicas = builder.desiredReplicas;
        this.status = builder.status;
    }

    public static ServiceHealthSnapshot unknown(String source, String reason) {
        return new Builder()
                .source(source)
                .observedAt(null)
                .stale(true)
                .reason(reason)
                .cpuPercent(null)
                .memoryUsageMb(null)
                .memoryLimitMb(null)
                .restartCount(null)
                .readyReplicas(null)
                .desiredReplicas(null)
                .status("UNKNOWN")
                .build();
    }

    public static ServiceHealthSnapshot limitReason(
            String source, Instant observedAt, int desiredReplicas, Integer readyReplicas,
            Integer restartCount, Integer cpuPercent, Integer memoryUsageMb, Integer memoryLimitMb,
            String status, boolean something, String reason) {
        return new Builder()
                .source(source)
                .observedAt(observedAt)
                .stale(something)
                .reason(reason)
                .cpuPercent(cpuPercent)
                .memoryUsageMb(memoryUsageMb)
                .memoryLimitMb(memoryLimitMb)
                .restartCount(restartCount)
                .readyReplicas(readyReplicas)
                .desiredReplicas(desiredReplicas)
                .status(status)
                .build();
    }

    public String source() { return source; }
    public Instant observedAt() { return observedAt; }
    public boolean stale() { return stale; }
    public String reason() { return reason; }
    public Integer cpuPercent() { return cpuPercent; }
    public Integer memoryUsageMb() { return memoryUsageMb; }
    public Integer memoryLimitMb() { return memoryLimitMb; }
    public Integer restartCount() { return restartCount; }
    public Integer readyReplicas() { return readyReplicas; }
    public Integer desiredReplicas() { return desiredReplicas; }
    public String status() { return status; }

    public static class Builder {
        private String source;
        private Instant observedAt;
        private boolean stale;
        private String reason;
        private Integer cpuPercent;
        private Integer memoryUsageMb;
        private Integer memoryLimitMb;
        private Integer restartCount;
        private Integer readyReplicas;
        private Integer desiredReplicas;
        private String status;

        private Builder() {}

        public Builder source(String source) {
            this.source = source; return this;
        }

        public Builder observedAt(Instant observedAt) {
            this.observedAt = observedAt; return this;
        }

        public Builder stale(boolean stale) {
            this.stale = stale; return this;
        }

        public Builder reason(String reason) {
            this.reason = reason; return this;
        }

        public Builder cpuPercent(Integer cpuPercent) {
            this.cpuPercent = cpuPercent; return this;
        }

        public Builder memoryUsageMb(Integer memoryUsageMb) {
            this.memoryUsageMb = memoryUsageMb; return this;
        }

        public Builder memoryLimitMb(Integer memoryLimitMb) {
            this.memoryLimitMb = memoryLimitMb; return this;
        }

        public Builder restartCount(Integer restartCount) {
            this.restartCount = restartCount; return this;
        }

        public Builder readyReplicas(Integer readyReplicas) {
            this.readyReplicas = readyReplicas; return this;
        }

        public Builder desiredReplicas(Integer desiredReplicas) {
            this.desiredReplicas = desiredReplicas; return this;
        }

        public Builder status(String status) {
            this.status = status; return this;
        }

        public ServiceHealthSnapshot build() {
            return new ServiceHealthSnapshot(this);
        }
    }
}