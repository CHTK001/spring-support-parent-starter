package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.AgentRuntimeStateProvider;
import com.chua.common.support.utils.PathContainment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * AI business ownership of native runtime artifacts and session mappings.
 *
 * <p>State is scoped under the already authorized workspace. Native transcripts
 * and the successful UUID mapping remain together so resume never points at a
 * different user's CLI home. Cleanup and retention are business responsibilities.</p>
 *
 * @author CH
 */
public final class WorkspaceAgentRuntimeStateProvider implements AgentRuntimeStateProvider {

    /** Authorized existing workspace; storage roots are never selected by utils. */
    private final Path workspace;

    /** Optional application-owned native process retention. */
    private final AgentRuntimeResourceRegistry resources;

    /**
     * Creates a provider without eagerly writing platform data.
     *
     * @param workspace authorized existing workspace
     * @throws IOException workspace could not be resolved
     */
    public WorkspaceAgentRuntimeStateProvider(Path workspace) throws IOException {
        this(workspace, null);
    }

    /**
     * Creates a provider with application-owned live runtime retention.
     *
     * @param workspace authorized existing workspace
     * @param resources optional host lifecycle registry
     * @throws IOException workspace could not be resolved
     */
    public WorkspaceAgentRuntimeStateProvider(Path workspace, AgentRuntimeResourceRegistry resources) throws IOException {
        if (workspace == null || !Files.isDirectory(workspace)) {
            throw new IllegalArgumentException("Native runtime state requires an authorized workspace");
        }
        this.workspace = workspace.toRealPath();
        this.resources = resources;
    }

    /** @param namespace opaque runtime identity @return borrowed state lease
     * @throws IOException business state could not be accessed */
    @Override
    public State open(String namespace) throws IOException {
        AgentRuntimeStateProvider.requireNamespace(namespace);
        Path agentRoot = privateDirectory(workspace, ".agent");
        Path nativeRoot = privateDirectory(agentRoot, "native");
        Path directory = privateDirectory(nativeRoot, namespace);
        return new State() {
            /** @return private native runtime home parent */
            @Override
            public Path directory() { return directory; }

            /** @return the most recent successful native UUID
             * @throws IOException mapping could not be read */
            @Override
            public String loadSessionId() throws IOException {
                Path mapping = PathContainment.requireUnaliased(directory, directory.resolve("native-session"));
                if (!Files.exists(mapping)) {
                    return null;
                }
                if (Files.size(mapping) > 128) {
                    throw new IOException("Native CLI session mapping is invalid");
                }
                return AgentRuntimeStateProvider.requireSessionId(Files.readString(mapping, StandardCharsets.UTF_8).trim());
            }

            /** @param sessionId successful native UUID
             * @throws IOException mapping could not be committed */
            @Override
            public void saveSessionId(String sessionId) throws IOException {
                String value = AgentRuntimeStateProvider.requireSessionId(sessionId);
                if (value == null) {
                    throw new IllegalArgumentException("A successful native session UUID is required");
                }
                Path mapping = PathContainment.requireUnaliased(directory, directory.resolve("native-session"));
                Path pending = Files.createTempFile(directory, "native-session-", ".pending");
                try {
                    Files.writeString(pending, value, StandardCharsets.UTF_8);
                    PathContainment.requireUnaliased(directory, mapping);
                    try {
                        Files.move(pending, mapping, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException unsupported) {
                        Files.move(pending, mapping, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(pending);
                }
            }

            /** @param key configuration identity @param type resource type @param factory resource constructor
             * @param <T> resource type @return exclusive lease @throws IOException acquisition failed */
            @Override
            public <T extends AutoCloseable> Resource<T> acquireResource(
                    String key, Class<T> type, ResourceFactory<T> factory) throws IOException {
                PathContainment.requireUnaliased(nativeRoot, directory);
                return resources == null ? State.super.acquireResource(key, type, factory)
                        : resources.acquire(directory, key, type, factory);
            }
        };
    }

    /**
     * Creates one private, unaliased descendant of a checked parent.
     *
     * @param parent checked parent
     * @param child fixed or validated child name
     * @return existing private directory
     * @throws IOException directory creation failed
     */
    private static Path privateDirectory(Path parent, String child) throws IOException {
        Path directory = PathContainment.requireUnaliased(parent, parent.resolve(child));
        Files.createDirectories(directory);
        PathContainment.requireUnaliased(parent, directory);
        if (Files.getFileStore(directory).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
        return directory;
    }
}
