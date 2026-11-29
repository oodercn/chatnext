package net.ooder.chatnext.mcp;

import net.ooder.chatnext.service.ToolRegistry;
import net.ooder.sdk.mcp.McpToolDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpToolAdapterTest {

    @Test
    void exposesSanitizedPrefixedName() {
        assertEquals("mcp_my_server_do_thing",
                McpToolAdapter.exposeName("my server!", "do/thing"));
        assertEquals("mcp_fake_add", McpToolAdapter.exposeName("fake", "add"));
    }

    @Test
    void truncatesLongNames() {
        String name = McpToolAdapter.exposeName("server", "a".repeat(80));
        assertTrue(name.length() <= 64, name);
        assertEquals(name.replaceAll("[^A-Za-z0-9_-]", "_"), name);
    }

    @Test
    void normalizesSchemaAndDelegatesCall() throws Exception {
        McpToolDescriptor info = new McpToolDescriptor("add", "add two numbers", Map.of("type", "object"));
        McpToolAdapter adapter = new McpToolAdapter("fake", info,
                (tool, args) -> tool + ":" + args.get("a"));
        assertEquals("mcp_fake_add", adapter.name());
        assertEquals("object", adapter.parameters().get("type"));
        assertNotNull(adapter.parameters().get("properties"));
        assertEquals("add:2", adapter.execute(Map.of("a", 2)));
        assertFalse(adapter.description().isBlank());
    }

    @Test
    void registersIntoRegistry() {
        ToolRegistry registry = new ToolRegistry(List.of(), new com.fasterxml.jackson.databind.ObjectMapper());
        McpToolDescriptor info = new McpToolDescriptor("ping", "ping", Map.of());
        registry.register(new McpToolAdapter("s1", info, (tool, args) -> "pong"));
        assertTrue(registry.has("mcp_s1_ping"));
        assertEquals("pong", registry.execute("mcp_s1_ping", "{}"));
    }
}
