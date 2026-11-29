package net.ooder.chatnext.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.service.ToolRegistry;
import net.ooder.sdk.mcp.McpServerConfig;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpServerManagerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void rejectsStdioCommandOutsideWhitelist() {
        ToolRegistry registry = new ToolRegistry(List.of(), mapper);
        McpProperties properties = new McpProperties();
        properties.setAllowedCommands(List.of());
        McpServerManager manager = new McpServerManager(registry, properties, mapper);

        McpServerConfig config = new McpServerConfig();
        config.setName("bad");
        config.setTransport("stdio");
        config.setCommand(List.of("npx", "-y", "something"));

        manager.startOne(config);

        Map<String, Object> status = manager.statuses().get(0);
        assertEquals("ERROR", status.get("state"));
        assertTrue(String.valueOf(status.get("error")).contains("not allowed"), String.valueOf(status));
        assertFalse(registry.has("mcp_bad_add"));
        manager.shutdown();
    }

    @Test
    void rejectsStdioServerWithoutCommand() {
        ToolRegistry registry = new ToolRegistry(List.of(), mapper);
        McpProperties properties = new McpProperties();
        properties.setAllowedCommands(List.of("java"));
        McpServerManager manager = new McpServerManager(registry, properties, mapper);

        McpServerConfig config = new McpServerConfig();
        config.setName("empty");
        config.setTransport("stdio");

        manager.startOne(config);

        Map<String, Object> status = manager.statuses().get(0);
        assertEquals("ERROR", status.get("state"));
        assertTrue(String.valueOf(status.get("error")).contains("requires command"), String.valueOf(status));
        manager.shutdown();
    }

    @Test
    void startsFakeStdioServerAndRegistersTools() {
        ToolRegistry registry = new ToolRegistry(List.of(), mapper);
        McpProperties properties = new McpProperties();
        properties.setAllowedCommands(List.of("java"));
        McpServerManager manager = new McpServerManager(registry, properties, mapper);

        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        McpServerConfig config = new McpServerConfig();
        config.setName("fake");
        config.setTransport("stdio");
        config.setCommand(List.of(java, "-cp", System.getProperty("java.class.path"),
                FakeMcpServer.class.getName()));

        manager.startOne(config);
        try {
            Map<String, Object> status = manager.statuses().get(0);
            assertEquals("READY", status.get("state"), String.valueOf(status));
            assertEquals(2, status.get("tools"));
            assertTrue(registry.has("mcp_fake_add"));
            assertEquals("5", registry.execute("mcp_fake_add", "{\"a\":2,\"b\":3}"));
        } finally {
            manager.shutdown();
        }
    }
}
