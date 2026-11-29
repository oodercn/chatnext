package net.ooder.chatnext.service.tool;

import net.ooder.chatnext.config.ChatNextProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 工作目录沙箱：文件类工具统一通过它解析路径，拒绝穿越与符号链接逃逸。
 */
public class ToolSandbox {

    private final Path root;
    private final Path realRoot;

    public ToolSandbox(ChatNextProperties properties) throws IOException {
        this.root = Path.of(properties.getWorkDir()).toAbsolutePath().normalize();
        Files.createDirectories(root);
        this.realRoot = root.toRealPath();
    }

    public Path root() {
        return root;
    }

    /** 解析必须已存在的路径（文件或目录）。 */
    public Path resolveExisting(String rawPath) throws IOException {
        if (rawPath == null || rawPath.isBlank()) {
            throw new IllegalArgumentException("path is required");
        }
        Path requested = root.resolve(rawPath).normalize();
        requireInside(requested, rawPath);
        if (!Files.exists(requested)) {
            throw new IllegalArgumentException("path not found: " + rawPath);
        }
        Path real = requested.toRealPath();
        if (!real.startsWith(realRoot)) {
            throw new IllegalArgumentException("path escapes the workspace after resolving links: " + rawPath);
        }
        return real;
    }

    /**
     * 解析待写入路径；目标可以不存在，但父目录必须已存在且位于沙箱内。
     */
    public Path resolveForWrite(String rawPath) throws IOException {
        if (rawPath == null || rawPath.isBlank()) {
            throw new IllegalArgumentException("path is required");
        }
        Path requested = root.resolve(rawPath).normalize();
        requireInside(requested, rawPath);
        Path parent = requested.getParent();
        if (parent == null || !Files.exists(parent)) {
            throw new IllegalArgumentException("parent directory not found: " + rawPath);
        }
        Path realParent = parent.toRealPath();
        if (!realParent.startsWith(realRoot)) {
            throw new IllegalArgumentException("path escapes the workspace after resolving links: " + rawPath);
        }
        if (Files.exists(requested)) {
            Path real = requested.toRealPath();
            if (!real.startsWith(realRoot)) {
                throw new IllegalArgumentException("path escapes the workspace after resolving links: " + rawPath);
            }
        }
        return realParent.resolve(requested.getFileName().toString());
    }

    private void requireInside(Path requested, String rawPath) {
        if (!requested.startsWith(root)) {
            throw new IllegalArgumentException("path escapes the workspace: " + rawPath);
        }
    }
}
