package net.ooder.chatnext.service.tool;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FileWriteTool implements Tool {

    private final ChatNextProperties properties;
    private final ToolProperties tools;
    private ToolSandbox sandbox;

    public FileWriteTool(ChatNextProperties properties, ToolProperties tools) {
        this.properties = properties;
        this.tools = tools;
    }

    @PostConstruct
    public void init() throws IOException {
        sandbox = new ToolSandbox(properties);
    }

    @Override
    public String name() {
        return "file.write";
    }

    @Override
    public String description() {
        return "Write UTF-8 text to a file under the chatnext workspace. Parent directory must exist.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("path", Map.of("type", "string", "description", "Path relative to the workspace root"));
        props.put("content", Map.of("type", "string", "description", "UTF-8 content to write"));
        props.put("overwrite", Map.of("type", "boolean", "description", "Overwrite when the file exists", "default", true));
        return Map.of(
                "type", "object",
                "properties", props,
                "required", List.of("path", "content"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String rawPath = String.valueOf(arguments.getOrDefault("path", "")).trim();
        String content = String.valueOf(arguments.getOrDefault("content", ""));
        boolean overwrite = !(arguments.get("overwrite") instanceof Boolean b) || b;

        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        int maxBytes = tools.getFile().getMaxBytes();
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException("content exceeds limit: " + bytes.length + " > " + maxBytes);
        }
        Path target = sandbox.resolveForWrite(rawPath);
        if (Files.exists(target) && !overwrite) {
            throw new IllegalArgumentException("file already exists: " + rawPath);
        }
        if (Files.isDirectory(target)) {
            throw new IllegalArgumentException("path is a directory: " + rawPath);
        }
        Files.write(target, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE);
        return "wrote " + bytes.length + " bytes to " + rawPath;
    }
}
