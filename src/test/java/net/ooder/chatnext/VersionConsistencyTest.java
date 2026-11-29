package net.ooder.chatnext;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 版本唯一来源校验：pom、README、lite 页、compose 镜像 tag 必须一致，
 * /api/chat/health 必须从 jar 读取版本而不是硬编码。
 */
class VersionConsistencyTest {

    private static final Pattern PROJECT_VERSION = Pattern.compile(
            "<artifactId>chatnext</artifactId>\\s*<version>([^<]+)</version>");
    private static final Pattern LITE_VERSION = Pattern.compile("id=\"appVersion\">([^<]+)<");
    private static final Pattern COMPOSE_IMAGE = Pattern.compile(
            "image:\\s*chatnext:\\$\\{CHATNEXT_VERSION:-([^}]+)}");

    @Test
    void versionIsConsistentAcrossArtifacts() throws Exception {
        String pom = Files.readString(Path.of("pom.xml"));
        String version = firstMatch(PROJECT_VERSION, pom, "pom version");

        assertEquals(version, firstMatch(PROJECT_VERSION, Files.readString(Path.of("README.md")),
                "README maven coordinate"), "README maven 坐标与 pom 版本不一致");
        assertEquals(version, firstMatch(LITE_VERSION,
                Files.readString(Path.of("src/main/resources/static/lite.html")),
                "lite.html version"), "lite.html 回退版本与 pom 不一致");
        assertEquals(version, firstMatch(COMPOSE_IMAGE, Files.readString(Path.of("docker-compose.yml")),
                "docker-compose image tag"), "compose 镜像 tag 与 pom 不一致");
    }

    @Test
    void healthEndpointDerivesVersionFromJar() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/net/ooder/chatnext/api/ChatController.java"));
        assertTrue(source.contains("getImplementationVersion()"),
                "health 必须读取 jar 的 Implementation-Version");
    }

    @Test
    void noHardcodedVersionInProductionSources() throws Exception {
        List<Path> sources;
        try (var stream = Files.walk(Path.of("src/main/java"))) {
            sources = stream.filter(path -> path.toString().endsWith(".java")).toList();
        }
        for (Path source : sources) {
            String text = Files.readString(source);
            assertFalse(text.contains("chatnext-mvp/"),
                    "发现硬编码客户端版本: " + source);
        }
    }

    private static String firstMatch(Pattern pattern, String text, String label) {
        Matcher matcher = pattern.matcher(text);
        assertTrue(matcher.find(), "未找到 " + label);
        return matcher.group(1).trim();
    }
}
