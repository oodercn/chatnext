package net.ooder.chatnext.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import net.ooder.chatnext.service.ToolRegistry;
import net.ooder.sdk.mcp.HttpMcpTransport;
import net.ooder.sdk.mcp.McpClient;
import net.ooder.sdk.mcp.McpServerConfig;
import net.ooder.sdk.mcp.McpToolDescriptor;
import net.ooder.sdk.mcp.McpTransport;
import net.ooder.sdk.mcp.StdioMcpTransport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * MCP 服务生命周期：启动时异步连接各 Server，发现工具并注册到 {@link ToolRegistry}。
 *
 * <p>单个 Server 失败不会影响应用启动，失败原因通过 {@code /api/chat/mcp/status} 暴露。</p>
 */
@Component
public class McpServerManager {

    private static final Logger log = LoggerFactory.getLogger(McpServerManager.class);

    private final ToolRegistry registry;
    private final McpProperties properties;
    private final ObjectMapper mapper;

    private final Map<String, Map<String, Object>> statuses = new ConcurrentSkipListMap<>();
    private final List<McpTransport> transports = new ArrayList<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public McpServerManager(ToolRegistry registry, McpProperties properties, ObjectMapper mapper) {
        this.registry = registry;
        this.properties = properties;
        this.mapper = mapper;
    }

    @PostConstruct
    public void bootstrap() {
        if (!properties.isEnabled()) {
            log.info("mcp disabled");
            return;
        }
        List<McpServerConfig> servers = properties.getServers();
        if (servers == null || servers.isEmpty()) {
            log.info("mcp enabled but no servers configured");
            return;
        }
        executor.submit(() -> {
            for (McpServerConfig config : servers) {
                if (config == null || !config.isEnabled()) {
                    continue;
                }
                startOne(config);
            }
        });
    }

    /** 启动单个 Server；包级可见，便于测试与后续热加载。 */
    void startOne(McpServerConfig config) {
        String name = config.getName() == null || config.getName().isBlank()
                ? "unnamed-" + statuses.size() : config.getName();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("name", name);
        status.put("transport", config.getTransport());
        status.put("state", "STARTING");
        status.put("tools", 0);
        statuses.put(name, status);

        McpTransport transport = null;
        try {
            String kind = config.getTransport() == null ? "stdio" : config.getTransport().toLowerCase(Locale.ROOT);
            if ("stdio".equals(kind)) {
                requireAllowedCommand(config);
                transport = new StdioMcpTransport(config, mapper);
            } else if ("http".equals(kind)) {
                transport = new HttpMcpTransport(config, mapper);
            } else {
                throw new IllegalArgumentException("unsupported mcp transport: " + config.getTransport());
            }
            transport.start();
            transports.add(transport);

            McpClient client = new McpClient(name, transport, mapper, timeoutOf(config));
            client.initialize();
            List<McpToolDescriptor> tools = client.listTools();
            List<String> allow = config.getTools();

            int registered = 0;
            List<String> names = new ArrayList<>();
            for (McpToolDescriptor info : tools) {
                if (allow != null && !allow.isEmpty() && !allow.contains(info.name())) {
                    continue;
                }
                McpToolAdapter adapter = new McpToolAdapter(name, info,
                        (toolName, arguments) -> client.callTool(toolName, arguments));
                if (registry.has(adapter.name())) {
                    log.warn("mcp tool name collision, skipped: {}", adapter.name());
                    continue;
                }
                registry.register(adapter);
                names.add(adapter.name());
                registered++;
            }

            status.put("state", "READY");
            status.put("tools", registered);
            status.put("toolNames", names);
            status.put("endpoint", transport.describe());
            log.info("mcp server ready: {} tools={}", name, registered);
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            status.put("state", "ERROR");
            status.put("error", message);
            log.warn("mcp server failed: {} - {}", name, message);
            if (transport != null) {
                transport.close();
                transports.remove(transport);
            }
        }
    }

    private void requireAllowedCommand(McpServerConfig config) {
        if (config.getCommand() == null || config.getCommand().isEmpty()) {
            throw new IllegalArgumentException("stdio server requires command: " + config.getName());
        }
        List<String> allowed = properties.getAllowedCommands();
        String executable = Path.of(config.getCommand().get(0)).getFileName().toString();
        String normalized = executable.toLowerCase(Locale.ROOT).replaceAll("\\.(exe|cmd|bat)$", "");
        boolean ok = allowed != null && allowed.stream()
                .map(item -> item.toLowerCase(Locale.ROOT).replaceAll("\\.(exe|cmd|bat)$", ""))
                .anyMatch(item -> item.equals(normalized));
        if (!ok) {
            throw new SecurityException("mcp stdio command is not allowed: " + config.getCommand().get(0)
                    + " (add it to chatnext.mcp.allowed-commands)");
        }
    }

    private long timeoutOf(McpServerConfig config) {
        return config.getTimeoutMs() > 0 ? config.getTimeoutMs() : 30_000L;
    }

    public List<Map<String, Object>> statuses() {
        return new ArrayList<>(statuses.values());
    }

    public boolean enabled() {
        return properties.isEnabled();
    }

    @PreDestroy
    public void shutdown() {
        for (McpTransport transport : transports) {
            try {
                transport.close();
            } catch (Exception e) {
                log.debug("close mcp transport failed: {}", e.getMessage());
            }
        }
        transports.clear();
        executor.shutdownNow();
        try {
            executor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
