package net.ooder.chatnext.service.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolExpansionTest {

    @TempDir
    Path temp;

    private ChatNextProperties properties;
    private ToolProperties tools;
    private ObjectMapper mapper;

    @BeforeEach
    void setUp() throws Exception {
        properties = new ChatNextProperties();
        properties.setWorkDir(temp.toString());
        tools = new ToolProperties();
        mapper = new ObjectMapper();
        Files.createDirectories(temp);
    }

    @Test
    void writeReadAndList() throws Exception {
        FileWriteTool write = new FileWriteTool(properties, tools);
        write.init();
        write.execute(Map.of("path", "a.txt", "content", "hello\nworld"));

        FileReadTool read = new FileReadTool(properties, tools);
        read.init();
        assertEquals("hello\nworld", read.execute(Map.of("path", "a.txt")));

        FileListTool list = new FileListTool(properties, mapper);
        list.init();
        String json = list.execute(Map.of());
        assertTrue(json.contains("a.txt"), json);
    }

    @Test
    void patchReplacesLines() throws Exception {
        FileWriteTool write = new FileWriteTool(properties, tools);
        write.init();
        write.execute(Map.of("path", "p.txt", "content", "l1\nl2\nl3"));

        FilePatchTool patch = new FilePatchTool(properties, tools);
        patch.init();
        patch.execute(Map.of("path", "p.txt", "startLine", 2, "content", "changed"));

        assertEquals("l1\nchanged\nl3", Files.readString(temp.resolve("p.txt")));
    }

    @Test
    void writeRejectsTraversalAndOversize() throws Exception {
        FileWriteTool write = new FileWriteTool(properties, tools);
        write.init();
        assertThrows(IllegalArgumentException.class,
                () -> write.execute(Map.of("path", "../escape.txt", "content", "x")));

        tools.getFile().setMaxBytes(4);
        assertThrows(IllegalArgumentException.class,
                () -> write.execute(Map.of("path", "big.txt", "content", "12345")));
    }

    @Test
    void patchRejectsInvalidRange() throws Exception {
        Files.writeString(temp.resolve("p.txt"), "only");
        FilePatchTool patch = new FilePatchTool(properties, tools);
        patch.init();
        assertThrows(IllegalArgumentException.class,
                () -> patch.execute(Map.of("path", "p.txt", "startLine", 5, "content", "x")));
        assertEquals("only", Files.readString(temp.resolve("p.txt")));
    }

    @Test
    void httpPostRequiresAllowList() {
        HttpPostTool post = new HttpPostTool(tools);
        assertThrows(IllegalArgumentException.class, () -> post.execute(Map.of(
                "url", "https://example.com/api", "body", "{}")));

        tools.getHttp().setAllowedHosts(List.of("example.com"));
        assertThrows(IllegalArgumentException.class, () -> post.execute(Map.of(
                "url", "https://evil.test/api", "body", "{}")));
    }

    @Test
    void jsonQueryResolvesPath() throws Exception {
        JsonQueryTool tool = new JsonQueryTool(mapper);
        String result = tool.execute(Map.of(
                "json", "{\"a\":{\"b\":[{\"c\":7}]}}",
                "path", "a.b[0].c"));
        assertEquals("7", result);
        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
                "json", "{\"a\":1}", "path", "x.y")));
    }

    @Test
    void shellDisabledByDefault() throws Exception {
        ShellTool shell = new ShellTool(properties, tools);
        shell.init();
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> shell.execute(Map.of("command", List.of("cmd", "/c", "echo hi"))));
        assertTrue(error.getMessage().contains("disabled"));
    }

    @Test
    void shellHonoursAllowListWhenEnabled() throws Exception {
        tools.getShell().setEnabled(true);
        tools.getShell().setAllowedCommands(List.of("cmd"));
        ShellTool shell = new ShellTool(properties, tools);
        shell.init();

        String output = shell.execute(Map.of("command", List.of("cmd", "/c", "echo hi")));
        assertTrue(output.contains("exit=0"), output);
        assertTrue(output.toLowerCase().contains("hi"), output);

        assertThrows(IllegalArgumentException.class,
                () -> shell.execute(Map.of("command", List.of("powershell", "-Command", "echo hi"))));
    }
}
