package net.ooder.chatnext.mcp;

import net.ooder.sdk.mcp.McpServerConfig;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * MCP 客户端配置。
 *
 * <pre>
 * chatnext:
 *   mcp:
 *     enabled: true
 *     allowed-commands: [npx, node]
 *     servers:
 *       - name: everything
 *         transport: stdio
 *         command: [npx, -y, "@modelcontextprotocol/server-everything"]
 * </pre>
 */
@ConfigurationProperties(prefix = "chatnext.mcp")
public class McpProperties {

    /** 是否启用 MCP 客户端。 */
    private boolean enabled = true;

    /**
     * stdio 允许执行的命令白名单（按可执行文件名匹配）。
     * 默认为空，表示不允许启动任何本地 MCP 进程，需要显式配置。
     */
    private List<String> allowedCommands = new ArrayList<>();

    /** MCP Server 列表。 */
    private List<McpServerConfig> servers = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getAllowedCommands() {
        return allowedCommands;
    }

    public void setAllowedCommands(List<String> allowedCommands) {
        this.allowedCommands = allowedCommands;
    }

    public List<McpServerConfig> getServers() {
        return servers;
    }

    public void setServers(List<McpServerConfig> servers) {
        this.servers = servers;
    }
}
