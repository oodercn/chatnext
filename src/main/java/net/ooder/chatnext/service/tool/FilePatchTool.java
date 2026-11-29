package net.ooder.chatnext.service.tool;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 按行区间替换文件内容；失败不落盘。 */
@Component
public class FilePatchTool implements Tool {

    private final ChatNextProperties properties;
    private final ToolProperties tools;
    private ToolSandbox sandbox;

    public FilePatchTool(ChatNextProperties properties, ToolProperties tools) {
        this.properties = properties;
        this.tools = tools;
    }

    @PostConstruct
    public void init() throws IOException {
        sandbox = new ToolSandbox(properties);
    }

    @Override
    public String name() {
        return "file.patch";
    }

    @Override
    public String description() {
        return "Replace an inclusive line range in a UTF-8 text file. Use empty content to delete lines.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("path", Map.of("type", "string", "description", "Path relative to the workspace root"));
        props.put("startLine", Map.of("type", "integer", "description", "1-based start line (inclusive)"));
        props.put("endLine", Map.of("type", "integer", "description", "1-based end line (inclusive); defaults to startLine"));
        props.put("content", Map.of("type", "string", "description", "Replacement text; may be empty", "default", ""));
        return Map.of(
                "type", "object",
                "properties", props,
                "required", List.of("path", "startLine"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String rawPath = String.valueOf(arguments.getOrDefault("path", "")).trim();
        int start = arguments.get("startLine") instanceof Number n ? n.intValue() : -1;
        int end = arguments.get("endLine") instanceof Number n ? n.intValue() : start;
        String replacement = String.valueOf(arguments.getOrDefault("content", ""));

        Path target = sandbox.resolveExisting(rawPath);
        if (Files.isDirectory(target)) {
            throw new IllegalArgumentException("path is a directory: " + rawPath);
        }
        if (Files.size(target) > tools.getFile().getMaxBytes()) {
            throw new IllegalArgumentException("file exceeds patch limit: " + rawPath);
        }
        String original = Files.readString(target, StandardCharsets.UTF_8);
        String newline = original.contains("\r\n") ? "\r\n" : "\n";
        String[] lines = original.split("\r?\n", -1);
        if (start < 1 || end < start || end > lines.length) {
            throw new IllegalArgumentException("invalid line range: " + start + "-" + end
                    + " (file has " + lines.length + " lines)");
        }

        StringBuilder updated = new StringBuilder();
        for (int i = 0; i < start - 1; i++) {
            updated.append(lines[i]).append(newline);
        }
        if (!replacement.isEmpty()) {
            updated.append(replacement.replace("\r\n", "\n").replace("\n", newline));
            if (!replacement.endsWith("\n")) {
                updated.append(newline);
            }
        }
        for (int i = end; i < lines.length; i++) {
            updated.append(lines[i]);
            if (i < lines.length - 1) {
                updated.append(newline);
            }
        }

        byte[] bytes = updated.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > tools.getFile().getMaxBytes()) {
            throw new IllegalArgumentException("patched content exceeds limit: " + bytes.length);
        }
        Path temp = Files.createTempFile(target.getParent(), ".patch-", ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailure) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return "patched lines " + start + "-" + end + " in " + rawPath;
    }
}
