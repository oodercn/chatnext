package net.ooder.chatnext.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.model.ToolCall;
import net.ooder.chatnext.service.tool.FileReadTool;
import net.ooder.chatnext.service.tool.HttpFetchTool;
import net.ooder.chatnext.service.tool.TimeTool;
import net.ooder.chatnext.store.LlmConfigStore;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatServiceTest {

    @TempDir
    Path temp;

    private ChatService service(SqliteStore store, LlmSettingsStore settings, ToolRegistry registry,
                                LlmClient llm, ChatNextProperties properties, StreamRegistry streams) throws Exception {
        LlmConfigStore configStore = new LlmConfigStore(properties, settings);
        configStore.init();
        LlmModelService models = new LlmModelService(configStore, store, llm, settings);
        return new ChatService(store, registry, llm, properties, streams, models);
    }

    @Test
    void runsToolLoopAndPersistsMessages() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("chatnext.db").toString());
        properties.setSettingsPath(temp.resolve("llm-settings.json").toString());
        properties.setWorkDir(temp.resolve("workspace").toString());

        ObjectMapper mapper = new ObjectMapper();
        SqliteStore store = new SqliteStore(properties, mapper);
        store.init();
        LlmSettingsStore settings = new LlmSettingsStore(properties, mapper);
        settings.init();
        FileReadTool fileRead = new FileReadTool(properties, new ToolProperties());
        fileRead.init();
        ToolRegistry registry = new ToolRegistry(
                List.of(new TimeTool(), new HttpFetchTool(), fileRead), mapper);

        ChatService service = service(store, settings, registry, new FakeLlm(), properties, new StreamRegistry());
        RecordingSink sink = new RecordingSink();
        service.run(null, "现在几点？", "general", sink);

        assertNotNull(sink.complete);
        assertTrue(sink.types.contains("connected"));
        assertTrue(sink.types.contains("step"));
        assertTrue(sink.types.contains("tool_call"));
        assertTrue(sink.types.contains("token"));
        assertTrue(sink.types.contains("complete"));

        String conversationId = String.valueOf(((Map<?, ?>) sink.connected.data()).get("conversationId"));
        assertEquals(2, store.listMessages(conversationId, 20).size());
        assertEquals("assistant", store.listMessages(conversationId, 20).get(1).role());
        assertTrue(store.listEvents(conversationId, 20).stream()
                .anyMatch(event -> "tool_call".equals(event.type())));
    }

    @Test
    void stopsWhenCancelled() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("stop.db").toString());
        properties.setSettingsPath(temp.resolve("stop-settings.json").toString());
        properties.setWorkDir(temp.resolve("stop-workspace").toString());

        ObjectMapper mapper = new ObjectMapper();
        SqliteStore store = new SqliteStore(properties, mapper);
        store.init();
        LlmSettingsStore settings = new LlmSettingsStore(properties, mapper);
        settings.init();
        FileReadTool fileRead = new FileReadTool(properties, new ToolProperties());
        fileRead.init();
        ToolRegistry registry = new ToolRegistry(
                List.of(new TimeTool(), new HttpFetchTool(), fileRead), mapper);
        StreamRegistry streams = new StreamRegistry();
        ChatService service = service(store, settings, registry, new SlowLlm(), properties, streams);

        RecordingSink sink = new RecordingSink();
        Thread worker = new Thread(() -> service.run(null, "slow please", "general", sink));
        worker.start();
        long deadline = System.currentTimeMillis() + 3000;
        while (sink.connected == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertNotNull(sink.connected);
        String conversationId = String.valueOf(((Map<?, ?>) sink.connected.data()).get("conversationId"));
        streams.cancel(conversationId);
        worker.join(5000);

        assertNotNull(sink.complete);
        assertEquals(Boolean.TRUE, ((Map<?, ?>) sink.complete.data()).get("stopped"));
    }

    @Test
    void emitsErrorWhenLlmFails() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("error.db").toString());
        properties.setSettingsPath(temp.resolve("error-settings.json").toString());
        properties.setWorkDir(temp.resolve("error-workspace").toString());

        ObjectMapper mapper = new ObjectMapper();
        SqliteStore store = new SqliteStore(properties, mapper);
        store.init();
        LlmSettingsStore settings = new LlmSettingsStore(properties, mapper);
        settings.init();
        FileReadTool fileRead = new FileReadTool(properties, new ToolProperties());
        fileRead.init();
        ToolRegistry registry = new ToolRegistry(
                List.of(new TimeTool(), new HttpFetchTool(), fileRead), mapper);

        ChatService service = service(store, settings, registry, new FailingLlm(), properties, new StreamRegistry());
        RecordingSink sink = new RecordingSink();
        service.run(null, "fail please", "general", sink);

        assertTrue(sink.types.contains("error"));
        assertTrue(sink.completed);
    }

    private static final class FakeLlm implements LlmClient {
        private int calls;

        @Override
        public LlmResult chatStream(LlmSettings settings, List<Map<String, Object>> messages,
                                    List<Map<String, Object>> tools, LlmListener listener) {
            calls++;
            if (calls == 1) {
                return new LlmResult("", List.of(new ToolCall("call_1", "time.now", "{}")));
            }
            listener.onToken("现在是测试时间。");
            return new LlmResult("现在是测试时间。", List.of());
        }

        @Override
        public LlmTestResult test(LlmSettings settings) {
            return new LlmTestResult(true, "connected");
        }
    }

    private static final class SlowLlm implements LlmClient {
        @Override
        public LlmResult chatStream(LlmSettings settings, List<Map<String, Object>> messages,
                                    List<Map<String, Object>> tools, LlmListener listener) throws Exception {
            listener.onToken("part1");
            Thread.sleep(800);
            listener.onToken("part2");
            return new LlmResult("part1part2", List.of());
        }

        @Override
        public LlmTestResult test(LlmSettings settings) {
            return new LlmTestResult(true, "connected");
        }
    }

    private static final class FailingLlm implements LlmClient {
        @Override
        public LlmResult chatStream(LlmSettings settings, List<Map<String, Object>> messages,
                                    List<Map<String, Object>> tools, LlmListener listener) {
            throw new IllegalStateException("boom");
        }

        @Override
        public LlmTestResult test(LlmSettings settings) {
            return new LlmTestResult(false, "boom");
        }
    }

    private static final class RecordingSink implements ChatEventSink {
        private final List<String> types = new ArrayList<>();
        private final List<Event> events = new ArrayList<>();
        private Event connected;
        private Event complete;
        private boolean completed;

        @Override
        public void event(String type, Object data) {
            types.add(type);
            Event event = new Event(type, data);
            events.add(event);
            if ("connected".equals(type)) {
                connected = event;
            }
            if ("complete".equals(type)) {
                complete = event;
            }
        }

        @Override
        public void complete() {
            completed = true;
        }
    }

    private record Event(String type, Object data) {
    }
}
