package net.ooder.chatnext.service.tool;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 受限 shell：默认关闭；开启后只允许执行白名单命令，工作目录固定在 workspace 内。
 */
@Component
@ConditionalOnProperty(name = "chatnext.tools.shell.enabled", havingValue = "true")
public class ShellTool implements Tool {

    private static final int MAX_OUTPUT_BYTES = 64 * 1024;

    private final ChatNextProperties properties;
    private final ToolProperties tools;
    private ToolSandbox sandbox;

    public ShellTool(ChatNextProperties properties, ToolProperties tools) {
        this.properties = properties;
        this.tools = tools;
    }

    @PostConstruct
    public void init() throws IOException {
        sandbox = new ToolSandbox(properties);
    }

    @Override
    public String name() {
        return "shell";
    }

    @Override
    public String description() {
        return "Run an allow-listed command inside the workspace. Disabled by default.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("command", Map.of("type", "array", "items", Map.of("type", "string"),
                "description", "Command and arguments, e.g. [\"cmd\",\"/c\",\"dir\"]"));
        props.put("cwd", Map.of("type", "string", "description", "Working directory under workspace", "default", "."));
        props.put("timeoutSeconds", Map.of("type", "integer", "description", "Timeout in seconds", "default", 10));
        return Map.of(
                "type", "object",
                "properties", props,
                "required", List.of("command"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        if (!tools.getShell().isEnabled()) {
            throw new IllegalArgumentException("shell tool is disabled (set chatnext.tools.shell.enabled=true)");
        }
        List<String> command = commandOf(arguments.get("command"));
        if (command.isEmpty()) {
            throw new IllegalArgumentException("command is required");
        }
        requireAllowed(command.get(0));
        int timeout = arguments.get("timeoutSeconds") instanceof Number n ? n.intValue() : 10;
        timeout = Math.max(1, Math.min(timeout, 60));

        String cwd = String.valueOf(arguments.getOrDefault("cwd", ".")).trim();
        Path directory = sandbox.resolveExisting(cwd.isEmpty() ? "." : cwd);
        if (!Files.isDirectory(directory)) {
            throw new IllegalArgumentException("cwd is not a directory: " + cwd);
        }

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(directory.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        Thread reader = Thread.ofVirtual().start(() -> {
            try {
                buffer.writeBytes(process.getInputStream().readNBytes(MAX_OUTPUT_BYTES));
            } catch (IOException ignored) {
                // 进程结束时流关闭
            }
        });

        boolean finished = process.waitFor(timeout, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            process.waitFor(2, TimeUnit.SECONDS);
            reader.join(2000);
            throw new IllegalStateException("command timed out after " + timeout + "s");
        }
        reader.join(2000);
        String output = buffer.toString(StandardCharsets.UTF_8);
        if (output.length() > MAX_OUTPUT_BYTES) {
            output = output.substring(0, MAX_OUTPUT_BYTES) + "\n...[truncated]";
        }
        return "exit=" + process.exitValue() + "\n" + output;
    }

    private List<String> commandOf(Object value) {
        List<String> command = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    command.add(String.valueOf(item));
                }
            }
        } else if (value instanceof String text && !text.isBlank()) {
            for (String part : text.trim().split("\\s+")) {
                command.add(part);
            }
        }
        return command;
    }

    private void requireAllowed(String executable) {
        String normalized = Path.of(executable).getFileName().toString()
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\.(exe|cmd|bat)$", "");
        for (String allowed : tools.getShell().getAllowedCommands()) {
            if (allowed == null || allowed.isBlank()) {
                continue;
            }
            String candidate = allowed.toLowerCase(Locale.ROOT).replaceAll("\\.(exe|cmd|bat)$", "");
            if (candidate.equals(normalized)) {
                return;
            }
        }
        throw new IllegalArgumentException("command is not allowed: " + executable
                + " (add it to chatnext.tools.shell.allowed-commands)");
    }
}
