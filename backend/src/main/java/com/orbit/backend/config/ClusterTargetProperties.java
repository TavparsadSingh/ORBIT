package com.orbit.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "orbit.kubeconfig")
public class ClusterTargetProperties {

    private String directory;
    private List<String> authPluginAllowlist;

    public String getDirectory() {
        return directory;
    }

    public void setDirectory(String directory) {
        this.directory = directory;
    }

    public List<String> getAuthPluginAllowlist() {
        return authPluginAllowlist;
    }

    public void setAuthPluginAllowlist(List<String> authPluginAllowlist) {
        this.authPluginAllowlist = authPluginAllowlist;
    }

    public File getDirectoryFile() {
        if (directory == null || directory.isBlank()) {
            return null;
        }
        return new File(directory).getAbsoluteFile();
    }
}