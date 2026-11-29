package net.ooder.chatnext.service.tool;

import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class HttpFetchTool implements Tool {

    private static final int DEFAULT_MAX_CHARS = 8000;
    private static final int MAX_BYTES = 256 * 1024;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Override
    public String name() {
        return "http.fetch";
    }

    @Override
    public String description() {
        return "Fetch a public HTTP/HTTPS URL and return status, content type and a truncated body.";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("url", Map.of("type", "string", "description", "Public http/https URL"));
        properties.put("maxChars", Map.of("type", "integer", "description", "Maximum characters to return", "default", DEFAULT_MAX_CHARS));
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.of("url"),
                "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) throws Exception {
        String rawUrl = String.valueOf(arguments.getOrDefault("url", "")).trim();
        if (rawUrl.isEmpty()) {
            throw new IllegalArgumentException("url is required");
        }
        int maxChars = arguments.get("maxChars") instanceof Number n ? n.intValue() : DEFAULT_MAX_CHARS;
        maxChars = Math.max(200, Math.min(maxChars, 20000));

        URI uri = URI.create(rawUrl);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IllegalArgumentException("only http/https URLs are allowed");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("url host is missing");
        }
        rejectPrivateHost(host);

        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "chatnext-mvp/5.0.0")
                .GET()
                .build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        String contentType = response.headers().firstValue("content-type").orElse("application/octet-stream");
        byte[] body = response.body() == null ? new byte[0] : response.body();
        if (body.length > MAX_BYTES) {
            byte[] truncated = new byte[MAX_BYTES];
            System.arraycopy(body, 0, truncated, 0, MAX_BYTES);
            body = truncated;
        }
        boolean textual = contentType.contains("text")
                || contentType.contains("json")
                || contentType.contains("xml")
                || contentType.contains("javascript")
                || contentType.contains("yaml");
        String text = textual
                ? new String(body, StandardCharsets.UTF_8)
                : "[binary content omitted, " + body.length + " bytes]";
        if (text.length() > maxChars) {
            text = text.substring(0, maxChars) + "\n...[truncated]";
        }
        return "HTTP " + response.statusCode() + "\nContent-Type: " + contentType + "\n\n" + text;
    }

    private void rejectPrivateHost(String host) throws Exception {
        String normalized = host.toLowerCase();
        if (normalized.equals("localhost") || normalized.endsWith(".local") || normalized.endsWith(".internal")) {
            throw new IllegalArgumentException("private host is not allowed");
        }
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (address.isAnyLocalAddress()
                    || address.isLoopbackAddress()
                    || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress()
                    || address.isMulticastAddress()) {
                throw new IllegalArgumentException("private address is not allowed: " + address.getHostAddress());
            }
        }
    }
}
