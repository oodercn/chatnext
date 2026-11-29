package net.ooder.chatnext.service.tool;

import net.ooder.chatnext.config.ToolProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 受限的 HTTP POST：域名白名单 + 私网拒绝 + 体积上限。 */
@Component
public class HttpPostTool implements Tool {

    private static final int MAX_BODY_BYTES = 256 * 1024;
    private static final int DEFAULT_MAX_CHARS = 8000;

    private final ToolProperties tools;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public HttpPostTool(ToolProperties tools) {
        this.tools = tools;
    }

    @Override
    public String name() {
        return "http.post";
    }

    @Override
    public String description() {
        return "POST a body to an allow-listed HTTPS host and return status and a truncated response.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("url", Map.of("type", "string", "description", "http/https URL on an allow-listed host"));
        props.put("body", Map.of("type", "string", "description", "Request body"));
        props.put("contentType", Map.of("type", "string", "description", "Content-Type header", "default", "application/json"));
        props.put("maxChars", Map.of("type", "integer", "description", "Maximum characters to return", "default", DEFAULT_MAX_CHARS));
        return Map.of(
                "type", "object",
                "properties", props,
                "required", List.of("url", "body"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String rawUrl = String.valueOf(arguments.getOrDefault("url", "")).trim();
        String body = String.valueOf(arguments.getOrDefault("body", ""));
        String contentType = String.valueOf(arguments.getOrDefault("contentType", "application/json"));
        int maxChars = arguments.get("maxChars") instanceof Number n ? n.intValue() : DEFAULT_MAX_CHARS;
        maxChars = Math.max(200, Math.min(maxChars, 20000));

        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        if (payload.length > MAX_BODY_BYTES) {
            throw new IllegalArgumentException("request body too large: " + payload.length);
        }
        URI uri = URI.create(rawUrl);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IllegalArgumentException("only http/https URLs are allowed");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("url host is missing");
        }
        HostGuard.requireAllowed(host, tools.getHttp().getAllowedHosts());
        HostGuard.rejectPrivate(host);

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "chatnext-mvp/5.1")
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        String responseType = response.headers().firstValue("content-type").orElse("application/octet-stream");
        byte[] responseBody = response.body() == null ? new byte[0] : response.body();
        if (responseBody.length > MAX_BODY_BYTES) {
            byte[] truncated = new byte[MAX_BODY_BYTES];
            System.arraycopy(responseBody, 0, truncated, 0, MAX_BODY_BYTES);
            responseBody = truncated;
        }
        String text = new String(responseBody, StandardCharsets.UTF_8);
        if (text.length() > maxChars) {
            text = text.substring(0, maxChars) + "\n...[truncated]";
        }
        return "HTTP " + response.statusCode() + "\nContent-Type: " + responseType + "\n\n" + text;
    }
}
