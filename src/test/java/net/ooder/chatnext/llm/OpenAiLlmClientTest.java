package net.ooder.chatnext.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiLlmClientTest {

    @Test
    void parsesSseTokensAndToolCalls() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String payload = """
                data: {"choices":[{"delta":{"content":"Hel"}}]}

                data: {"choices":[{"delta":{"content":"lo"}}]}

                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"time.now","arguments":"{}"}}]}}]}

                data: [DONE]

                """;
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
                output.flush();
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            LlmSettings settings = new LlmSettings("openai", "http://127.0.0.1:" + port + "/v1", "", "test-model", 0.2);
            OpenAiLlmClient client = new OpenAiLlmClient(new ObjectMapper());
            List<String> tokens = new ArrayList<>();
            LlmResult result = client.chatStream(
                    settings,
                    List.of(Map.of("role", "user", "content", "hi")),
                    List.of(),
                    new LlmClient.LlmListener() {
                        @Override
                        public void onToken(String text) {
                            tokens.add(text);
                        }

                        @Override
                        public void onThinking(String text) {
                        }
                    });
            assertEquals("Hello", result.content());
            assertEquals(List.of("Hel", "lo"), tokens);
            assertEquals(1, result.toolCalls().size());
            assertEquals("time.now", result.toolCalls().get(0).name());
            assertEquals("call_1", result.toolCalls().get(0).id());
            assertTrue(result.toolCalls().get(0).arguments().contains("{}"));
        } finally {
            server.stop(0);
        }
    }
}
