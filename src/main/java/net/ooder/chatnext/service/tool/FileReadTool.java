package net.ooder.chatnext.service.tool;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FileReadTool implements Tool {

    private static final int DEFAULT_MAX_BYTES = 64 * 1024;

    private final ChatNextProperties properties;
    private final ToolProperties tools;
    private ToolSandbox sandbox;

    public FileReadTool(ChatNextProperties properties, ToolProperties tools) {
        this.properties = properties;
        this.tools = tools;
    }

    @PostConstruct
    public void init() throws IOException {
        sandbox = new ToolSandbox(properties);
    }

    @Override
    public String name() {
        return "file.read";
    }

    @Override
    public String description() {
        return "Read a UTF-8 text file under the configured chatnext workspace directory.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> propertiesMap = new LinkedHashMap<>();
        propertiesMap.put("path", Map.of("type", "string", "description", "Path relative to the workspace root"));
        propertiesMap.put("maxBytes", Map.of("type", "integer", "description", "Maximum bytes to read", "default", DEFAULT_MAX_BYTES));
        return Map.of(
                "type", "object",
                "properties", propertiesMap,
                "required", List.of("path"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String rawPath = String.valueOf(arguments.getOrDefault("path", "")).trim();
        int maxBytes = arguments.get("maxBytes") instanceof Number n ? n.intValue() : DEFAULT_MAX_BYTES;
        maxBytes = Math.max(1, Math.min(maxBytes, DEFAULT_MAX_BYTES * 8));
        maxBytes = Math.min(maxBytes, tools.getFile().getMaxBytes());

        Path real = sandbox.resolveExisting(rawPath);
        if (Files.isDirectory(real)) {
            throw new IllegalArgumentException("path is a directory: " + rawPath);
        }
        long size = Files.size(real);
        byte[] bytes = Files.readAllBytes(real);
        int limit = (int) Math.min(Math.min(size, maxBytes), bytes.length);
        if (limit < bytes.length) {
            byte[] truncated = new byte[limit];
            System.arraycopy(bytes, 0, truncated, 0, limit);
            bytes = truncated;
        }
        for (int i = 0; i < Math.min(bytes.length, 2048); i++) {
            if (bytes[i] == 0) {
                throw new IllegalArgumentException("binary file is not supported");
            }
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (size > limit) {
            text += "\n...[truncated at " + limit + " bytes]";
        }
        return text;
    }
}
