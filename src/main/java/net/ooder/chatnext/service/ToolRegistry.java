package net.ooder.chatnext.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.model.ToolInfo;
import net.ooder.chatnext.service.tool.Tool;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;

@Component
public class ToolRegistry {

    private final Map<String, Tool> tools = new ConcurrentSkipListMap<>();
    private final ObjectMapper mapper;

    public ToolRegistry(List<Tool> toolList, ObjectMapper mapper) {
        this.mapper = mapper;
        for (Tool tool : toolList) {
            tools.put(tool.name(), tool);
        }
    }

    /** 运行期注册工具（MCP 服务在启动后异步发现工具）。 */
    public void register(Tool tool) {
        tools.put(tool.name(), tool);
    }

    public boolean has(String name) {
        return tools.containsKey(name);
    }

    public List<ToolInfo> list() {
        List<ToolInfo> result = new ArrayList<>();
        for (Tool tool : tools.values()) {
            result.add(new ToolInfo(tool.name(), tool.description(), tool.parameters()));
        }
        return result;
    }

    public List<Map<String, Object>> openAiTools() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Tool tool : tools.values()) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", tool.name());
            function.put("description", tool.description());
            function.put("parameters", tool.parameters());
            result.add(Map.of("type", "function", "function", function));
        }
        return result;
    }

    public String execute(String name, String argumentsJson) {
        Tool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("unknown tool: " + name);
        }
        Map<String, Object> arguments = Map.of();
        if (argumentsJson != null && !argumentsJson.isBlank()) {
            try {
                arguments = mapper.readValue(argumentsJson, new TypeReference<Map<String, Object>>() {
                });
            } catch (Exception e) {
                throw new IllegalArgumentException("invalid tool arguments: " + e.getMessage(), e);
            }
        }
        try {
            return tool.execute(arguments);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }
}
