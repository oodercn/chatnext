package net.ooder.chatnext.mcp;

import net.ooder.chatnext.service.tool.Tool;
import net.ooder.sdk.mcp.McpToolDescriptor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把 MCP 工具适配为 chatnext 的 {@link Tool}。
 *
 * <p>暴露名统一加 {@code mcp_<server>_} 前缀，避免与内置工具或其他 MCP 服务冲突。</p>
 */
public class McpToolAdapter implements Tool {

    /** 真正的调用入口，便于单测替换。 */
    public interface Invoker {
        String call(String toolName, Map<String, Object> arguments) throws Exception;
    }

    private final String name;
    private final String remoteName;
    private final String description;
    private final Map<String, Object> parameters;
    private final Invoker invoker;

    public McpToolAdapter(String server, McpToolDescriptor info, Invoker invoker) {
        this.name = exposeName(server, info.name());
        this.remoteName = info.name();
        this.description = "[MCP:" + server + "] " + (info.description() == null ? "" : info.description());
        this.parameters = normalizeSchema(info.inputSchema());
        this.invoker = invoker;
    }

    /** 生成符合模型工具命名规范的名称：仅字母数字下划线短横线，且不超过 64 字符。 */
    public static String exposeName(String server, String tool) {
        String raw = "mcp_" + server + "_" + tool;
        String cleaned = raw.replaceAll("[^A-Za-z0-9_-]", "_").replaceAll("_+", "_");
        if (cleaned.length() > 64) {
            String hash = Integer.toHexString(raw.hashCode());
            cleaned = cleaned.substring(0, 64 - hash.length() - 1) + "_" + hash;
        }
        return cleaned;
    }

    private static Map<String, Object> normalizeSchema(Map<String, Object> schema) {
        Map<String, Object> value = new LinkedHashMap<>();
        if (schema != null) {
            value.putAll(schema);
        }
        value.putIfAbsent("type", "object");
        value.putIfAbsent("properties", Map.of());
        return value;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public Map<String, Object> parameters() {
        return parameters;
    }

    /** 上游 MCP 侧的真实工具名。 */
    public String remoteName() {
        return remoteName;
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        return invoker.call(remoteName, arguments);
    }
}
