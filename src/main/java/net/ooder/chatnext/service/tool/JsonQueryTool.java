package net.ooder.chatnext.service.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 本地 JSON 查询：支持 `a.b[0].c` 形式的路径。 */
@Component
public class JsonQueryTool implements Tool {

    private static final int MAX_INPUT_BYTES = 256 * 1024;

    private final ObjectMapper mapper;

    public JsonQueryTool(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String name() {
        return "json.query";
    }

    @Override
    public String description() {
        return "Parse a JSON string and return the value at a dot/bracket path such as items[0].name.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("json", Map.of("type", "string", "description", "JSON text"));
        props.put("path", Map.of("type", "string", "description", "Dot/bracket path; empty returns the whole document", "default", ""));
        return Map.of(
                "type", "object",
                "properties", props,
                "required", List.of("json"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String json = String.valueOf(arguments.getOrDefault("json", ""));
        String path = String.valueOf(arguments.getOrDefault("path", "")).trim();
        if (json.isBlank()) {
            throw new IllegalArgumentException("json is required");
        }
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_INPUT_BYTES) {
            throw new IllegalArgumentException("json input too large");
        }
        JsonNode node = mapper.readTree(json);
        if (path.isEmpty()) {
            return node.toString();
        }
        for (String part : path.split("\\.")) {
            String name = part;
            Integer index = null;
            int bracket = part.indexOf('[');
            if (bracket >= 0) {
                name = part.substring(0, bracket);
                String indexText = part.substring(bracket + 1, part.length() - 1);
                try {
                    index = Integer.parseInt(indexText);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("invalid array index in path: " + part);
                }
            }
            if (!name.isEmpty()) {
                node = node.get(name);
                if (node == null) {
                    throw new IllegalArgumentException("path not found: " + path);
                }
            }
            if (index != null) {
                if (!node.isArray() || index < 0 || index >= node.size()) {
                    throw new IllegalArgumentException("array index out of range: " + part);
                }
                node = node.get(index);
            }
        }
        return node.isTextual() ? node.asText() : node.toString();
    }
}
