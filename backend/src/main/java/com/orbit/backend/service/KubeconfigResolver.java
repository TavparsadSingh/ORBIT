package com.orbit.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orbit.backend.config.ClusterTargetProperties;
import com.orbit.backend.dto.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Resolves an opaque credential reference to a read-only kubeconfig inside the
 * deployment-configured directory and validates the context and any exec-auth
 * plugin before the file is used.
 *
 * <p>Paths, kubeconfig content, plugin arguments, tokens, and environment values
 * are never logged or returned to callers.</p>
 */
@Service
public class KubeconfigResolver {

    private static final Logger log = LoggerFactory.getLogger(KubeconfigResolver.class);

    static final Pattern CREDENTIAL_REF = Pattern.compile("[a-z0-9][a-z0-9-]{0,31}");
    private static final Pattern CONTEXT_NAME = Pattern.compile("[^\\s\\p{Cntrl}]{1,253}");
    private static final long MAX_KUBECONFIG_BYTES = 1024L * 1024L;

    private final ClusterTargetProperties properties;
    private final ObjectMapper objectMapper;

    public KubeconfigResolver(ClusterTargetProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /** Validates the credential file, exec-auth allowlist, and exact context name. */
    public Path validate(String credentialRef, String contextName) {
        Path file = resolve(credentialRef);
        validateExecPlugins(file);
        validateContext(file, contextName);
        return file;
    }

    /** Canonicalizes the mount and resolves exactly one credential file. */
    public Path resolve(String credentialRef) {
        if (credentialRef == null || !CREDENTIAL_REF.matcher(credentialRef).matches()) {
            throw invalid("credential reference is invalid");
        }
        String configuredDir = properties.getKubeconfigDir();
        if (configuredDir == null || configuredDir.isBlank()) {
            throw invalid("kubeconfig directory is not configured");
        }
        Path directory;
        try {
            Path configured = Path.of(configuredDir).toAbsolutePath().normalize();
            directory = configured.toRealPath();
        } catch (IOException | RuntimeException e) {
            throw invalid("kubeconfig directory is unavailable");
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw invalid("kubeconfig directory is unavailable");
        }

        Path file = directory.resolve(credentialRef + ".yaml").normalize();
        if (!file.startsWith(directory)) {
            throw invalid("credential reference escapes the kubeconfig directory");
        }
        if (Files.isSymbolicLink(file)) {
            throw invalid("credential file must not be a symlink");
        }
        try {
            Path canonicalFile = file.toRealPath();
            if (!canonicalFile.startsWith(directory) || !canonicalFile.getParent().equals(directory)) {
                throw invalid("credential file is outside the kubeconfig directory");
            }
            if (!Files.isRegularFile(canonicalFile, LinkOption.NOFOLLOW_LINKS)) {
                throw invalid("credential file is not a regular file");
            }
            if (!Files.isReadable(canonicalFile)) {
                throw invalid("credential file is not readable");
            }
            if (isWritable(canonicalFile)) {
                throw invalid("credential mount must be read-only");
            }
            return canonicalFile;
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException api) throw api;
            throw invalid("credential file is unavailable");
        }
    }

    /**
     * Reads the kubeconfig in memory (bounded to 1 MiB) and requires every
     * exec.command to canonicalize to an allowlisted absolute executable.
     */
    public void validateExecPlugins(Path kubeconfig) {
        try {
            long size = Files.size(kubeconfig);
            if (size <= 0 || size > MAX_KUBECONFIG_BYTES) {
                throw invalid("kubeconfig size is outside the supported bound");
            }
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setCodePointLimit((int) MAX_KUBECONFIG_BYTES);
            options.setMaxAliasesForCollections(50);
            options.setNestingDepthLimit(50);
            Yaml yaml = new Yaml(new SafeConstructor(options));
            Object loaded;
            try (Reader reader = new InputStreamReader(Files.newInputStream(kubeconfig), StandardCharsets.UTF_8)) {
                loaded = yaml.load(reader);
            }
            if (!(loaded instanceof Map<?, ?> root)) {
                throw invalid("kubeconfig structure is invalid");
            }
            Object users = root.get("users");
            if (users == null) return;
            if (!(users instanceof List<?> userList)) {
                throw invalid("kubeconfig users are invalid");
            }
            Set<Path> allowed = allowedExecutables();
            for (Object entry : userList) {
                if (!(entry instanceof Map<?, ?> userEntry)) {
                    throw invalid("kubeconfig user entry is invalid");
                }
                Object user = userEntry.get("user");
                if (!(user instanceof Map<?, ?> userMap)) continue;
                Object exec = userMap.get("exec");
                if (!(exec instanceof Map<?, ?> execMap)) continue;
                Object command = execMap.get("command");
                String rawCommand;
                if (command instanceof String value) {
                    rawCommand = value;
                } else if (command instanceof List<?> commandList && !commandList.isEmpty()
                        && commandList.get(0) instanceof String value) {
                    rawCommand = value;
                } else {
                    throw invalid("exec auth command is invalid");
                }
                Path canonical = canonicalExecutable(rawCommand);
                if (canonical == null || !allowed.contains(canonical)) {
                    throw invalid("exec auth plugin is not allowlisted");
                }
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[KubeconfigResolver] kubeconfig validation failed: {}", e.getClass().getSimpleName());
            throw invalid("kubeconfig could not be validated");
        }
    }

    /** Requires the context to appear exactly in kubectl's own context list. */
    public void validateContext(Path kubeconfig, String contextName) {
        if (contextName == null || !CONTEXT_NAME.matcher(contextName).matches()) {
            throw invalid("context name is invalid");
        }
        List<String> contexts;
        try {
            contexts = listContexts(kubeconfig);
        } catch (RuntimeException e) {
            throw invalid("context validation could not be performed");
        }
        if (contexts.stream().noneMatch(contextName::equals)) {
            throw invalid("configured context does not exist in the kubeconfig");
        }
    }

    /**
     * Seam for tests and the production kubectl probe. Overridable so unit tests
     * never require a running kubectl.
     */
    protected List<String> listContexts(Path kubeconfig) {
        List<String> command = List.of(
                "kubectl", "config", "get-contexts", "-o", "name",
                "--kubeconfig", kubeconfig.toString());
        Process process = null;
        Path output = null;
        try {
            output = Files.createTempFile("orbit-contexts-", ".log");
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectErrorStream(true);
            builder.redirectOutput(output.toFile());
            process = builder.start();
            if (!process.waitFor(properties.getKubectlTimeoutSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw invalid("context validation timed out");
            }
            if (process.exitValue() != 0) {
                throw invalid("context validation failed");
            }
            if (Files.size(output) > MAX_KUBECONFIG_BYTES) {
                throw invalid("context validation output exceeded the bound");
            }
            String text = Files.readString(output, StandardCharsets.UTF_8);
            List<String> contexts = new ArrayList<>();
            for (String line : text.split("\\R")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) contexts.add(trimmed);
            }
            return contexts;
        } catch (ApiException e) {
            throw e;
        } catch (InterruptedException e) {
            if (process != null) process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw invalid("context validation was interrupted");
        } catch (IOException | RuntimeException e) {
            if (process != null) process.destroyForcibly();
            throw invalid("context validation failed");
        } finally {
            if (output != null) {
                try {
                    Files.deleteIfExists(output);
                } catch (IOException ignored) {
                    // Best-effort cleanup outside the repository.
                }
            }
        }
    }

    private Set<Path> allowedExecutables() {
        String raw = properties.getAuthPluginAllowlistJson();
        if (raw == null || raw.isBlank()) {
            throw invalid("auth plugin allowlist is not configured");
        }
        try {
            JsonNode root = objectMapper.reader()
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(raw);
            if (root == null || !root.isArray()) {
                throw invalid("auth plugin allowlist must be a strict JSON array");
            }
            Set<Path> allowed = new LinkedHashSet<>();
            for (JsonNode item : root) {
                if (!item.isTextual() || item.asText().isBlank()) {
                    throw invalid("auth plugin allowlist entries must be absolute paths");
                }
                Path value = Path.of(item.asText());
                if (!value.isAbsolute()) {
                    throw invalid("auth plugin allowlist entries must be absolute paths");
                }
                allowed.add(value.toRealPath());
            }
            return allowed;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("auth plugin allowlist is invalid");
        }
    }

    private Path canonicalExecutable(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) return null;
        List<String> candidates = new ArrayList<>();
        Path direct = Path.of(rawCommand);
        if (direct.isAbsolute()) {
            candidates.add(rawCommand);
        } else {
            String path = System.getenv("PATH");
            if (path == null || path.isBlank()) return null;
            List<String> extensions = new ArrayList<>();
            extensions.add("");
            if (isWindows()) {
                String pathExt = System.getenv("PATHEXT");
                if (pathExt != null && !pathExt.isBlank()) {
                    for (String ext : pathExt.split(";")) {
                        if (!ext.isBlank()) extensions.add(ext.toLowerCase(Locale.ROOT));
                    }
                }
            }
            for (String directory : path.split(Pattern.quote(java.io.File.pathSeparator))) {
                if (directory.isBlank()) continue;
                for (String extension : extensions) {
                    candidates.add(Path.of(directory, rawCommand + extension).toString());
                }
            }
        }
        for (String candidate : candidates) {
            try {
                Path path = Path.of(candidate);
                if (Files.isRegularFile(path) && Files.isExecutable(path)) {
                    return path.toRealPath();
                }
            } catch (IOException | RuntimeException ignored) {
                // Try the next PATH candidate.
            }
        }
        return null;
    }

    private boolean isWritable(Path file) {
        if (Files.isWritable(file)) {
            // Windows read-only files can still report writable for administrators; the
            // POSIX check below is authoritative where the platform provides it.
            try {
                Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file);
                if (!permissions.contains(PosixFilePermission.GROUP_WRITE)
                        && !permissions.contains(PosixFilePermission.OTHERS_WRITE)
                        && !permissions.contains(PosixFilePermission.OWNER_WRITE)) {
                    return false;
                }
            } catch (UnsupportedOperationException ignored) {
                // Windows: Files.isWritable plus the DOS read-only attribute is the signal.
            } catch (IOException ignored) {
                return true;
            }
            return true;
        }
        return false;
    }

    private boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private ApiException invalid(String message) {
        return new ApiException("INVALID_TARGET_CONFIGURATION", message, HttpStatus.BAD_REQUEST);
    }
}
