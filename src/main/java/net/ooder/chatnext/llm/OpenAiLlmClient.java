package net.ooder.chatnext.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.sdk.drivers.llm.LlmDriver;
import net.ooder.sdk.drivers.llm.OpenAiCompatibleDriver;
import net.ooder.sdk.llm.model.ChatMessage;
import net.ooder.sdk.llm.model.DriverChatRequest;
import net.ooder.sdk.llm.model.DriverChatResponse;
import net.ooder.sdk.llm.model.FunctionCall;
import net.ooder.sdk.llm.model.FunctionDefinition;
import net.ooder.sdk.llm.model.JsonSchema;
import net.ooder.sdk.llm.model.ToolCall;
import net.ooder.sdk.llm.model.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * LLM client backed by the Ooder 5.0 baseline ({@code net.ooder:llm-sdk}).
 *
 * <p>The former hand-written OpenAI SSE parser is replaced by the SDK's
 * {@link OpenAiCompatibleDriver}; this class only adapts chatnext's request
 * model to the SDK model and maps streaming callbacks back to
 * {@link LlmListener}.</p>
 */
@Component
public class OpenAiLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiLlmClient.class);
    private static final int MAX_ERROR_BODY = 4096;
    private static final int STREAM_TIMEOUT_SECONDS = 180;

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
        LlmDriver driver = new OpenAiCompatibleDriver("openai-compatible", "5.0.0");
        LlmDriver.LlmConfig config = new LlmDriver.LlmConfig();
        config.setBaseUrl(settings.baseUrl());
        config.setModel(settings.model());
        // Ollama ignores the key, but the SDK driver requires a non-blank value.
        String apiKey = settings.apiKey();
        config.setApiKey(apiKey == null || apiKey.isBlank() ? "local" : apiKey);
        config.setTemperature(settings.temperature() == null ? 0.2d : settings.temperature());
        config.setTimeout(STREAM_TIMEOUT_SECONDS * 1000);
        driver.init(config);

        try {
            DriverChatRequest request = DriverChatRequest.create(settings.model(), toSdkMessages(messages));
            request.setTemperature(config.getTemperature());
            if (tools != null && !tools.isEmpty()) {
                request.setTools(toSdkTools(tools));
            }
            CompletableFuture<DriverChatResponse> future = driver.chatStream(request,
                    new LlmDriver.ChatStreamHandler() {
                        @Override
                        public void onToken(String token) {
                            if (token != null && !token.isEmpty() && listener != null) {
                                listener.onToken(token);
                            }
                        }

                        @Override
                        public void onReasoning(String reasoning) {
                            if (reasoning != null && !reasoning.isEmpty() && listener != null) {
                                listener.onThinking(reasoning);
                            }
                        }

                        @Override
                        public void onMessage(ChatMessage message) {
                            // Streaming deltas are handled by onToken/onReasoning.
                        }

                        @Override
                        public void onComplete(DriverChatResponse response) {
                            // Result is read from the future.
                        }

                        @Override
                        public void onError(Throwable error) {
                            log.debug("llm stream error: {}", error == null ? "" : error.getMessage());
                        }
                    });

            DriverChatResponse response;
            try {
                response = future.get(STREAM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                rethrowCancellation(e);
                throw new IOException("LLM stream failed: " + rootMessage(e), e);
            } catch (TimeoutException e) {
                throw new IOException("LLM stream timed out after " + STREAM_TIMEOUT_SECONDS + "s", e);
            }

            String content = "";
            List<net.ooder.chatnext.model.ToolCall> toolCalls = new ArrayList<>();
            if (response != null && response.getMessage() != null) {
                ChatMessage message = response.getMessage();
                content = message.getContent() == null ? "" : message.getContent();
                if (message.getToolCalls() != null) {
                    for (ToolCall call : message.getToolCalls()) {
                        String name = call.getFunction() == null ? "" : call.getFunction().getName();
                        if (name == null || name.isBlank()) {
                            continue;
                        }
                        String arguments = call.getFunction().getArguments() == null
                                ? "{}" : call.getFunction().getArguments();
                        String id = call.getId() == null || call.getId().isBlank()
                                ? "call_" + Integer.toHexString((name + arguments).hashCode())
                                : call.getId();
                        toolCalls.add(new net.ooder.chatnext.model.ToolCall(id, name, arguments));
                    }
                }
            }
            return new LlmResult(content, toolCalls);
        } finally {
            try {
                driver.close();
            } catch (Exception e) {
                log.debug("close llm driver failed: {}", e.getMessage());
            }
        }
    }

    private List<ChatMessage> toSdkMessages(List<Map<String, Object>> messages) {
        List<ChatMessage> result = new ArrayList<>();
        if (messages == null) {
            return result;
        }
        for (Map<String, Object> message : messages) {
            String role = stringValue(message.get("role"));
            String content = stringValue(message.get("content"));
            if ("assistant".equals(role) && message.get("tool_calls") instanceof List<?> calls) {
                List<ToolCall> sdkCalls = new ArrayList<>();
                for (Object item : calls) {
                    if (!(item instanceof Map<?, ?> call)) {
                        continue;
                    }
                    Object function = call.get("function");
                    String name = "";
                    String arguments = "{}";
                    if (function instanceof Map<?, ?> fn) {
                        name = stringValue(fn.get("name"));
                        arguments = stringValue(fn.get("arguments"));
                    }
                    sdkCalls.add(ToolCall.builder()
                            .id(stringValue(call.get("id")))
                            .type("function")
                            .function(FunctionCall.builder().name(name).arguments(arguments).build())
                            .build());
                }
                result.add(ChatMessage.builder()
                        .role("assistant")
                        .content(content)
                        .toolCalls(sdkCalls)
                        .build());
                continue;
            }
            if ("tool".equals(role)) {
                result.add(ChatMessage.builder()
                        .role("tool")
                        .content(content)
                        .toolCallId(stringValue(message.get("tool_call_id")))
                        .build());
                continue;
            }
            result.add(new ChatMessage(role == null ? "user" : role, content == null ? "" : content));
        }
        return result;
    }

    private List<ToolDefinition> toSdkTools(List<Map<String, Object>> tools) {
        List<ToolDefinition> result = new ArrayList<>();
        for (Map<String, Object> tool : tools) {
            if (tool == null || !(tool.get("function") instanceof Map<?, ?> function)) {
                continue;
            }
            JsonSchema schema = null;
            if (function.get("parameters") instanceof Map<?, ?> parameters) {
                schema = JsonSchema.builder()
                        .type(stringValue(parameters.get("type")))
                        .properties(asMap(parameters.get("properties")))
                        .required(asStringList(parameters.get("required")))
                        .additionalProperties(asBoolean(parameters.get("additionalProperties")))
                        .build();
            }
            result.add(ToolDefinition.builder()
                    .type("function")
                    .function(FunctionDefinition.builder()
                            .name(stringValue(function.get("name")))
                            .description(stringValue(function.get("description")))
                            .parameters(schema)
                            .build())
                    .build());
        }
        return result;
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

    /**
     * The SDK driver wraps listener failures in a RuntimeException; if the
     * listener asked to stop (ChatService cancellation), rethrow the original
     * exception so the stop path still works.
     */
    private void rethrowCancellation(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if ("CancelledException".equals(current.getClass().getSimpleName())) {
                if (current instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new IllegalStateException(current);
            }
            current = current.getCause() == current ? null : current.getCause();
        }
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private List<String> asStringList(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    private Boolean asBoolean(Object value) {
        return value instanceof Boolean bool ? bool : null;
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
