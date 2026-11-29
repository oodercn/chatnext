package net.ooder.chatnext.service.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FileListTool implements Tool {

    private final ChatNextProperties properties;
    private final ObjectMapper mapper;
    private ToolSandbox sandbox;

    public FileListTool(ChatNextProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    @PostConstruct
    public void init() throws IOException {
        sandbox = new ToolSandbox(properties);
    }

    @Override
    public String name() {
        return "file.list";
    }

    @Override
    public String description() {
        return "List files and directories under the configured chatnext workspace directory.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("path", Map.of("type", "string", "description", "Directory relative to workspace root", "default", "."));
        props.put("maxEntries", Map.of("type", "integer", "description", "Maximum entries to return", "default", 200));
        return Map.of("type", "object", "properties", props, "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String rawPath = String.valueOf(arguments.getOrDefault("path", ".")).trim();
        int maxEntries = arguments.get("maxEntries") instanceof Number n ? n.intValue() : 200;
        maxEntries = Math.max(1, Math.min(maxEntries, 1000));

        Path directory = sandbox.resolveExisting(rawPath.isEmpty() ? "." : rawPath);
        if (!Files.isDirectory(directory)) {
            throw new IllegalArgumentException("path is not a directory: " + rawPath);
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        try (var stream = Files.list(directory)) {
            for (Path path : stream.sorted().limit(maxEntries).toList()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", path.getFileName().toString());
                if (Files.isSymbolicLink(path)) {
                    item.put("type", "link");
                    item.put("size", 0);
                } else if (Files.isDirectory(path)) {
                    item.put("type", "directory");
                    item.put("size", 0);
                } else {
                    item.put("type", "file");
                    item.put("size", Files.size(path));
                }
                entries.add(item);
            }
        }
        return mapper.writeValueAsString(entries);
    }
}
