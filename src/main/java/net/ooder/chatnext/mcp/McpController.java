package net.ooder.chatnext.mcp;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** MCP 运行状态查询。 */
@RestController
@RequestMapping("/api/chat/mcp")
public class McpController {

    private final McpServerManager manager;

    public McpController(McpServerManager manager) {
        this.manager = manager;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("enabled", manager.enabled());
        value.put("servers", manager.statuses());
        return value;
    }
}
