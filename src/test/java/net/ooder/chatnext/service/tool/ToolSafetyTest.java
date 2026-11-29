package net.ooder.chatnext.service.tool;

import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolSafetyTest {

    @TempDir
    Path temp;

    @Test
    void fileReadReadsInsideWorkspace() throws Exception {
        Path work = temp.resolve("workspace");
        Files.createDirectories(work);
        Files.writeString(work.resolve("notes.txt"), "hello chatnext");

        ChatNextProperties properties = new ChatNextProperties();
        properties.setWorkDir(work.toString());
        FileReadTool tool = new FileReadTool(properties, new ToolProperties());
        tool.init();

        String result = tool.execute(Map.of("path", "notes.txt"));
        assertTrue(result.contains("hello chatnext"));
    }

    @Test
    void fileReadRejectsTraversal() throws Exception {
        Path work = temp.resolve("workspace");
        Files.createDirectories(work);
        Files.writeString(temp.resolve("secret.txt"), "secret");

        ChatNextProperties properties = new ChatNextProperties();
        properties.setWorkDir(work.toString());
        FileReadTool tool = new FileReadTool(properties, new ToolProperties());
        tool.init();

        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of("path", "../secret.txt")));
        assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("path", temp.resolve("secret.txt").toAbsolutePath().toString())));
    }

    @Test
    void httpFetchRejectsLoopbackAndPrivateHosts() {
        HttpFetchTool tool = new HttpFetchTool();
        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of("url", "http://127.0.0.1:8080")));
        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of("url", "http://localhost:8080")));
        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of("url", "http://10.0.0.1")));
        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of("url", "ftp://example.com")));
    }

    @Test
    void timeToolReturnsIsoAndEpoch() throws Exception {
        String result = new TimeTool().execute(Map.of());
        assertTrue(result.contains("iso"));
        assertTrue(result.contains("epochMillis"));
    }
}
