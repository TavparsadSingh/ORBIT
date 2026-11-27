package com.orbit.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Deployment-only configuration for Kubernetes targets.
 *
 * <p>No value here is accepted from an API request or persisted in the database.
 * {@code kubeconfigDir} is the canonical mount root; {@code authPluginAllowlistJson}
 * is a strict JSON array of absolute executable paths (empty by default).</p>
 */
@Component
@ConfigurationProperties(prefix = "orbit.cluster-target")
public class ClusterTargetProperties {

    private String kubeconfigDir = "";
    private String authPluginAllowlistJson = "[]";
    private long kubectlTimeoutSeconds = 8;

    public String getKubeconfigDir() { return kubeconfigDir; }
    public void setKubeconfigDir(String kubeconfigDir) { this.kubeconfigDir = kubeconfigDir; }

    public String getAuthPluginAllowlistJson() { return authPluginAllowlistJson; }
    public void setAuthPluginAllowlistJson(String authPluginAllowlistJson) {
        this.authPluginAllowlistJson = authPluginAllowlistJson;
    }

    public long getKubectlTimeoutSeconds() { return kubectlTimeoutSeconds; }
    public void setKubectlTimeoutSeconds(long kubectlTimeoutSeconds) {
        this.kubectlTimeoutSeconds = kubectlTimeoutSeconds;
    }
}
