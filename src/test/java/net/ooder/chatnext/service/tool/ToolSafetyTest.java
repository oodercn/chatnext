package net.ooder.chatnext.service.tool;

import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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
        assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of("path", "missing.txt")));
    }

    @Test
    void fileToolsRejectSymlinkEscape() throws Exception {
        Path work = Files.createDirectories(temp.resolve("workspace"));
        Path outside = Files.createDirectories(temp.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "top-secret");
        Path link = work.resolve("link");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            assumeTrue(false, "symbolic links are not supported in this environment: " + e.getMessage());
        }

        ChatNextProperties properties = new ChatNextProperties();
        properties.setWorkDir(work.toString());
        ToolProperties tools = new ToolProperties();

        FileReadTool read = new FileReadTool(properties, tools);
        read.init();
        FileWriteTool write = new FileWriteTool(properties, tools);
        write.init();
        FilePatchTool patch = new FilePatchTool(properties, tools);
        patch.init();

        // 读取：链接指向工作目录之外
        assertThrows(IllegalArgumentException.class, () -> read.execute(Map.of("path", "link/secret.txt")));
        // 写入：父目录是逃逸链接，且不得产生副作用
        assertThrows(IllegalArgumentException.class,
                () -> write.execute(Map.of("path", "link/evil.txt", "content", "x")));
        assertFalse(Files.exists(outside.resolve("evil.txt")));
        // 覆盖写：目标文件本身是逃逸链接
        Path fileLink = work.resolve("secret-link.txt");
        Files.createSymbolicLink(fileLink, outside.resolve("secret.txt"));
        assertThrows(IllegalArgumentException.class,
                () -> write.execute(Map.of("path", "secret-link.txt", "content", "x")));
        assertEquals("top-secret", Files.readString(outside.resolve("secret.txt")));
        // 补丁：同样拒绝
        assertThrows(IllegalArgumentException.class,
                () -> patch.execute(Map.of("path", "link/secret.txt", "startLine", 1, "content", "x")));
    }

    @Test
    void writeAndPatchRejectAbsolutePaths() throws Exception {
        Path work = Files.createDirectories(temp.resolve("workspace"));
        ChatNextProperties properties = new ChatNextProperties();
        properties.setWorkDir(work.toString());
        ToolProperties tools = new ToolProperties();

        FileWriteTool write = new FileWriteTool(properties, tools);
        write.init();
        FilePatchTool patch = new FilePatchTool(properties, tools);
        patch.init();

        String absolute = temp.resolve("outside.txt").toAbsolutePath().toString();
        assertThrows(IllegalArgumentException.class, () -> write.execute(Map.of("path", absolute, "content", "x")));
        assertThrows(IllegalArgumentException.class,
                () -> patch.execute(Map.of("path", absolute, "startLine", 1, "content", "x")));
        assertFalse(Files.exists(temp.resolve("outside.txt")));
    }

    @Test
    void writeRejectsOversizeContent() throws Exception {
        Path work = Files.createDirectories(temp.resolve("workspace"));
        ChatNextProperties properties = new ChatNextProperties();
        properties.setWorkDir(work.toString());
        ToolProperties tools = new ToolProperties();
        tools.getFile().setMaxBytes(8);

        FileWriteTool write = new FileWriteTool(properties, tools);
        write.init();

        assertThrows(IllegalArgumentException.class,
                () -> write.execute(Map.of("path", "big.txt", "content", "0123456789")));
        assertFalse(Files.exists(work.resolve("big.txt")));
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
    void hostGuardRejectsMetadataLinkLocalAndMulticast() throws Exception {
        // 云元数据地址（链路本地）
        assertThrows(IllegalArgumentException.class, () -> HostGuard.rejectPrivate("169.254.169.254"));
        // 任意地址与 IPv6 回环
        assertThrows(IllegalArgumentException.class, () -> HostGuard.rejectPrivate("0.0.0.0"));
        assertThrows(IllegalArgumentException.class, () -> HostGuard.rejectPrivate("::1"));
        // 组播
        assertThrows(IllegalArgumentException.class, () -> HostGuard.rejectPrivate("224.0.0.1"));
        // 内网域名后缀
        assertThrows(IllegalArgumentException.class, () -> HostGuard.rejectPrivate("printer.local"));
        assertThrows(IllegalArgumentException.class, () -> HostGuard.rejectPrivate("metadata.internal"));
    }

    @Test
    void allowListDoesNotMatchLookalikeSuffix() {
        List<String> allowed = List.of("example.com");
        // 精确与子域放行
        HostGuard.requireAllowed("example.com", allowed);
        HostGuard.requireAllowed("api.example.com", allowed);
        HostGuard.requireAllowed("API.EXAMPLE.COM", allowed);
        // 伪装域名与未配置白名单拒绝
        assertThrows(IllegalArgumentException.class, () -> HostGuard.requireAllowed("evil-example.com", allowed));
        assertThrows(IllegalArgumentException.class,
                () -> HostGuard.requireAllowed("example.com.evil.test", allowed));
        assertThrows(IllegalArgumentException.class, () -> HostGuard.requireAllowed("example.com", List.of()));
    }

    @Test
    void httpPostRejectsPrivateHostEvenWhenAllowListed() {
        ToolProperties tools = new ToolProperties();
        tools.getHttp().setAllowedHosts(List.of("127.0.0.1", "localhost"));
        HttpPostTool post = new HttpPostTool(tools);

        assertThrows(IllegalArgumentException.class, () -> post.execute(Map.of(
                "url", "http://127.0.0.1:9/api", "body", "{}")));
        assertThrows(IllegalArgumentException.class, () -> post.execute(Map.of(
                "url", "http://localhost:9/api", "body", "{}")));
    }

    @Test
    void httpPostRejectsOversizeBodyBeforeSending() {
        ToolProperties tools = new ToolProperties();
        tools.getHttp().setAllowedHosts(List.of("example.com"));
        HttpPostTool post = new HttpPostTool(tools);
        String body = "x".repeat(256 * 1024 + 1);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> post.execute(Map.of("url", "https://example.com/api", "body", body)));
        assertTrue(error.getMessage().contains("too large"), error.getMessage());
    }

    @Test
    void httpToolsDoNotFollowRedirects() throws Exception {
        assertEquals(HttpClient.Redirect.NEVER, clientOf(new HttpFetchTool()).followRedirects());
        assertEquals(HttpClient.Redirect.NEVER,
                clientOf(new HttpPostTool(new ToolProperties())).followRedirects());
    }

    private static HttpClient clientOf(Object tool) throws Exception {
        Field field = tool.getClass().getDeclaredField("http");
        field.setAccessible(true);
        return (HttpClient) field.get(tool);
    }

    @Test
    void timeToolReturnsIsoAndEpoch() throws Exception {
        String result = new TimeTool().execute(Map.of());
        assertTrue(result.contains("iso"));
        assertTrue(result.contains("epochMillis"));
    }
}
