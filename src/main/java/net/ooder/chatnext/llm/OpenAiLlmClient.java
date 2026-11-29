package net.ooder.chatnext.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.model.ToolCall;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Component
public class OpenAiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiLlmClient.class);
    private static final int MAX_ERROR_BODY = 4096;

    private final ObjectMapper mapper;
    private final HttpClient http;

    public OpenAiLlmClient(ObjectMapper mapper) {
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public LlmResult chatStream(LlmSettings settings,
                                List<Map<String, Object>> messages,
                                List<Map<String, Object>> tools,
                                LlmListener listener) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", settings.model());
        body.put("messages", messages);
        body.put("stream", true);
        if (settings.temperature() != null) {
            body.put("temperature", settings.temperature());
        }
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(settings.endpoint()))
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream, application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8));
        if (!settings.apiKey().isBlank()) {
            builder.header("Authorization", "Bearer " + settings.apiKey());
        }

        HttpResponse<InputStream> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            String error = readLimited(response.body(), MAX_ERROR_BODY);
            throw new IOException("LLM HTTP " + response.statusCode() + ": " + error);
        }
        String contentType = response.headers().firstValue("content-type").orElse("");
        if (contentType.contains("text/event-stream")) {
            return parseSse(response.body(), listener);
        }
        return parseJson(response.body());
    }

    private LlmResult parseSse(InputStream stream, LlmListener listener) throws IOException {
        StringBuilder content = new StringBuilder();
        Map<Integer, ToolCallAccumulator> calls = new TreeMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith(":")) {
                    continue;
                }
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty()) {
                    continue;
                }
                if ("[DONE]".equals(data)) {
                    break;
                }
                JsonNode node = mapper.readTree(data);
                JsonNode choices = node.path("choices");
                if (!choices.isArray() || choices.isEmpty()) {
                    continue;
                }
                JsonNode delta = choices.get(0).path("delta");
                appendText(delta, "content", content, listener, true);
                appendText(delta, "reasoning_content", null, listener, false);
                JsonNode toolCalls = delta.get("tool_calls");
                if (toolCalls != null && toolCalls.isArray()) {
                    for (int i = 0; i < toolCalls.size(); i++) {
                        JsonNode call = toolCalls.get(i);
                        int index = call.has("index") ? call.path("index").asInt(i) : i;
                        ToolCallAccumulator accumulator = calls.computeIfAbsent(index, k -> new ToolCallAccumulator());
                        if (call.hasNonNull("id")) {
                            accumulator.id = call.path("id").asText();
                        }
                        JsonNode function = call.path("function");
                        if (function.hasNonNull("name")) {
                            accumulator.name = function.path("name").asText();
                        }
                        if (function.hasNonNull("arguments")) {
                            accumulator.arguments.append(function.path("arguments").asText());
                        }
                    }
                }
            }
        }
        return new LlmResult(content.toString(), toToolCalls(calls));
    }

    private void appendText(JsonNode delta, String field, StringBuilder content,
                            LlmListener listener, boolean token) {
        JsonNode value = delta.get(field);
        if (value == null || value.isNull()) {
            return;
        }
        String text = value.asText();
        if (text == null || text.isEmpty()) {
            return;
        }
        if (token && content != null) {
            content.append(text);
            if (listener != null) {
                listener.onToken(text);
            }
        } else if (listener != null) {
            listener.onThinking(text);
        }
    }

    private LlmResult parseJson(InputStream stream) throws IOException {
        JsonNode root = mapper.readTree(readLimited(stream, 2 * 1024 * 1024));
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new IOException("LLM response missing choices");
        }
        JsonNode message = choices.get(0).path("message");
        String content = message.path("content").asText("");
        List<Map<String, Object>> toolCalls = new ArrayList<>();
        JsonNode calls = message.get("tool_calls");
        if (calls != null && calls.isArray()) {
            for (JsonNode call : calls) {
                Map<String, Object> value = new LinkedHashMap<>();
                value.put("id", call.path("id").asText());
                value.put("name", call.path("function").path("name").asText());
                value.put("arguments", call.path("function").path("arguments").asText());
                toolCalls.add(value);
            }
        }
        List<ToolCall> result = new ArrayList<>();
        for (Map<String, Object> call : toolCalls) {
            result.add(new ToolCall(String.valueOf(call.get("id")), String.valueOf(call.get("name")),
                    String.valueOf(call.get("arguments"))));
        }
        return new LlmResult(content, result);
    }

    private List<ToolCall> toToolCalls(Map<Integer, ToolCallAccumulator> calls) {
        List<ToolCall> result = new ArrayList<>();
        for (ToolCallAccumulator accumulator : calls.values()) {
            if (accumulator.name == null || accumulator.name.isBlank()) {
                continue;
            }
            String id = (accumulator.id == null || accumulator.id.isBlank())
                    ? "call_" + Integer.toHexString((accumulator.name + accumulator.arguments).hashCode())
                    : accumulator.id;
            result.add(new ToolCall(id, accumulator.name, accumulator.arguments.toString()));
        }
        return result;
    }

    private String readLimited(InputStream stream, int max) throws IOException {
        try (stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int read;
            while ((read = stream.read(buffer)) != -1) {
                int allowed = Math.min(read, max - total);
                if (allowed <= 0) {
                    break;
                }
                output.write(buffer, 0, allowed);
                total += allowed;
                if (total >= max) {
                    break;
                }
            }
            return output.toString(StandardCharsets.UTF_8);
        }
    }

    @Override
    public LlmTestResult test(LlmSettings settings) {
        try {
            String base = settings.baseUrl();
            while (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            String modelsUrl;
            if (base.endsWith("/chat/completions")) {
                modelsUrl = base.substring(0, base.length() - "/chat/completions".length()) + "/models";
            } else if (base.endsWith("/v1")) {
                modelsUrl = base + "/models";
            } else {
                modelsUrl = base + "/v1/models";
            }
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(modelsUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json")
                    .GET();
            if (!settings.apiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + settings.apiKey());
            }
            HttpResponse<InputStream> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() == 200) {
                return new LlmTestResult(true, "connected");
            }
            String error = readLimited(response.body(), 512);
            return new LlmTestResult(false, "HTTP " + response.statusCode() + ": " + error);
        } catch (Exception e) {
            log.warn("LLM connectivity test failed: {}", e.getMessage());
            return new LlmTestResult(false, e.getMessage());
        }
    }

    private static final class ToolCallAccumulator {
        private String id;
        private String name;
        private final StringBuilder arguments = new StringBuilder();
    }
}
