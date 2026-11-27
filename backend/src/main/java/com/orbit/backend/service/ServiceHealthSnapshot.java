package com.orbit.backend.service;

import java.time.Instant;

/**
 * One bounded health observation returned by the active cluster runtime.
 * Values remain nullable when the runtime did not collect that signal.
 */
public record ServiceHealthSnapshot(
        String status,
        String source,
        Instant observedAt,
        boolean stale,
        Integer desiredReplicas,
        Integer readyReplicas,
        Integer restartCount,
        Integer cpuPercent,
        Integer memoryUsageMb,
        Integer memoryLimitMb,
        String reason) {

    public static ServiceHealthSnapshot unknown(String source, String reason) {
        return new ServiceHealthSnapshot(
                "UNKNOWN", source, null, false,
                null, null, null, null, null, null, limitReason(reason));
    }

    public static ServiceHealthSnapshot limitReason(String source, Instant observedAt,
                                                     Integer desiredReplicas, Integer readyReplicas,
                                                     Integer restartCount, Integer cpuPercent,
                                                     Integer memoryUsageMb, Integer memoryLimitMb,
                                                     String status, boolean stale, String reason) {
        return new ServiceHealthSnapshot(status, source, observedAt, stale,
                desiredReplicas, readyReplicas, restartCount, cpuPercent,
                memoryUsageMb, memoryLimitMb, limitReason(reason));
    }

    private static String limitReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String singleLine = reason.replaceAll("[\r\n\t]", " ").trim();
        return singleLine.length() <= 256 ? singleLine : singleLine.substring(0, 256);
    }
}
