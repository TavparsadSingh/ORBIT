package com.orbit.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.config.ClusterTargetProperties;
import com.orbit.backend.dto.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class KubeconfigResolverTest {

    @TempDir
    Path tempDir;

    private KubeconfigResolver resolver(String allowlist) {
        ClusterTargetProperties properties = new ClusterTargetProperties();
        properties.setKubeconfigDir(tempDir.toString());
        properties.setAuthPluginAllowlistJson(allowlist);
        return new KubeconfigResolver(properties, new ObjectMapper());
    }

    private Path credentialFile(String ref, String content) throws IOException {
        Path file = tempDir.resolve(ref + ".yaml");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        assertTrue(file.toFile().setReadOnly());
        return file;
    }

    @Test
    void resolvesOnlyAValidatedReferenceInsideTheMountedDirectory() throws IOException {
        Path file = credentialFile("local-kind", "apiVersion: v1\nkind: Config\n");
        assertEquals(file.toRealPath(), resolver("[]").resolve("local-kind"));
    }

    @Test
    void rejectsTraversalAndInvalidReferenceSyntax() {
        ApiException traversal = assertThrows(ApiException.class,
                () -> resolver("[]").resolve("../local-kind"));
        assertEquals("INVALID_TARGET_CONFIGURATION", traversal.getCode());

        assertThrows(ApiException.class, () -> resolver("[]").resolve("LOCAL"));
        assertThrows(ApiException.class, () -> resolver("[]").resolve("a/b"));
        assertThrows(ApiException.class, () -> resolver("[]").resolve(""));
    }

    @Test
    void rejectsMissingFile() {
        assertThrows(ApiException.class, () -> resolver("[]").resolve("missing"));
    }

    @Test
    void rejectsNonRegularFile() throws IOException {
        Files.createDirectory(tempDir.resolve("local-kind.yaml"));
        assertThrows(ApiException.class, () -> resolver("[]").resolve("local-kind"));
    }

    @Test
    void rejectsSymlinkCredentialFile() throws IOException {
        Path target = tempDir.resolve("real.yaml");
        Files.writeString(target, "apiVersion: v1\n", StandardCharsets.UTF_8);
        Path link = tempDir.resolve("local-kind.yaml");
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "symlinks are unavailable in this environment");
        }
        assertThrows(ApiException.class, () -> resolver("[]").resolve("local-kind"));
    }

    @Test
    void rejectsWritableCredentialFile() throws IOException {
        Path file = tempDir.resolve("local-kind.yaml");
        Files.writeString(file, "apiVersion: v1\n", StandardCharsets.UTF_8);
        assertTrue(file.toFile().setWritable(true));
        assertThrows(ApiException.class, () -> resolver("[]").resolve("local-kind"));
    }

    @Test
    void rejectsUnreadableCredentialFileWhenPlatformSupportsPosixPermissions() throws IOException {
        Path file = credentialFile("local-kind", "apiVersion: v1\n");
        try {
            java.util.Set<java.nio.file.attribute.PosixFilePermission> permissions =
                    java.util.Set.of(java.nio.file.attribute.PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(file, permissions);
        } catch (UnsupportedOperationException e) {
            assumeTrue(false, "POSIX permissions are unavailable in this environment");
        }
        assertThrows(ApiException.class, () -> resolver("[]").resolve("local-kind"));
    }

    @Test
    void rejectsOversizedKubeconfig() throws IOException {
        Path file = tempDir.resolve("large.yaml");
        byte[] payload = new byte[(1024 * 1024) + 1];
        java.util.Arrays.fill(payload, (byte) 'a');
        Files.write(file, payload);
        assertThrows(ApiException.class, () -> resolver("[]").validateExecPlugins(file));
    }

    @Test
    void execPluginIsDeniedByDefaultAndAllowedOnlyByExactCanonicalPath() throws IOException {
        Path java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java");
        assumeTrue(Files.isExecutable(java), "test JDK executable is unavailable");
        String kubeconfig = """
                apiVersion: v1
                kind: Config
                users:
                  - name: operator
                    user:
                      exec:
                        apiVersion: client.authentication.k8s.io/v1
                        command: %s
                """.formatted(java);
        Path file = credentialFile("exec-target", kubeconfig);

        assertThrows(ApiException.class, () -> resolver("[]").validateExecPlugins(file));
        assertDoesNotThrow(() -> resolver("[\"" + java.toRealPath().toString().replace("\\", "\\\\") + "\"]")
                .validateExecPlugins(file));
    }

    @Test
    void rejectsUnallowlistedExecBeforeStartingContextValidationProcess() throws IOException {
        Path java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java");
        assumeTrue(Files.isExecutable(java), "test JDK executable is unavailable");
        String kubeconfig = """
                apiVersion: v1
                kind: Config
                users:
                  - name: operator
                    user:
                      exec:
                        apiVersion: client.authentication.k8s.io/v1
                        command: %s
                        args: ["-version"]
                        env:
                          - name: ACCESS_TOKEN
                            value: must-not-be-logged
                """.formatted(java);
        credentialFile("untrusted-exec", kubeconfig);
        java.util.concurrent.atomic.AtomicBoolean contextProbeStarted =
                new java.util.concurrent.atomic.AtomicBoolean();
        KubeconfigResolver guarded = new KubeconfigResolver(properties(), new ObjectMapper()) {
            @Override
            protected List<String> listContexts(Path kubeconfig) {
                contextProbeStarted.set(true);
                return List.of("kind-orbit-cluster");
            }
        };

        ApiException error = assertThrows(ApiException.class,
                () -> guarded.validate("untrusted-exec", "kind-orbit-cluster"));

        assertEquals("INVALID_TARGET_CONFIGURATION", error.getCode());
        assertFalse(contextProbeStarted.get(),
                "context kubectl process must not start for an unallowlisted exec command");
        assertFalse(error.getMessage().contains("must-not-be-logged"));
    }

    @Test
    void contextMustMatchExactlyBeforeUse() throws IOException {
        Path file = credentialFile("local-kind", "apiVersion: v1\n");
        KubeconfigResolver exact = new KubeconfigResolver(properties(), new ObjectMapper()) {
            @Override
            protected List<String> listContexts(Path kubeconfig) {
                return List.of("kind-orbit-cluster", "kind-other");
            }
        };
        assertDoesNotThrow(() -> exact.validateContext(file, "kind-orbit-cluster"));
        assertThrows(ApiException.class, () -> exact.validateContext(file, "missing-context"));
        assertThrows(ApiException.class, () -> exact.validateContext(file, "kind-orbit-cluster "));
    }

    private ClusterTargetProperties properties() {
        ClusterTargetProperties properties = new ClusterTargetProperties();
        properties.setKubeconfigDir(tempDir.toString());
        properties.setAuthPluginAllowlistJson("[]");
        return properties;
    }
}
