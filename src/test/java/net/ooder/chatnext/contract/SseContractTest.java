package net.ooder.chatnext.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.config.ToolProperties;
import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.model.ToolCall;
import net.ooder.chatnext.service.ChatEventSink;
import net.ooder.chatnext.service.ChatService;
import net.ooder.chatnext.service.LlmModelService;
import net.ooder.chatnext.service.StreamRegistry;
import net.ooder.chatnext.service.ToolRegistry;
import net.ooder.chatnext.service.tool.TimeTool;
import net.ooder.chatnext.store.LlmConfigStore;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SSE 契约测试：以 contracts/events.contract.json 为唯一契约来源，校验事件顺序、字段与状态流转。
 */
class SseContractTest {

    @TempDir
    Path temp;

    private final ObjectMapper mapper = new ObjectMapper();
    private JsonNode contract;

    @BeforeEach
    void loadContract() throws Exception {
        Path path = Path.of("contracts", "events.contract.json");
        assertTrue(Files.exists(path), "contract not found: " + path.toAbsolutePath());
        contract = mapper.readTree(Files.readString(path));
    }

    @Test
    void toolLoopSatisfiesContract() throws Exception {
        RecordingSink sink = run(new FakeLlm(), "现在几点？");

        validate(sink);
        assertTrue(sink.types().contains("tool_call"), sink.types().toString());
        assertTrue(sink.types().contains("token"), sink.types().toString());
        assertTrue(sink.types().indexOf("connected") == 0);
    }

    @Test
    void errorTurnSatisfiesContract() throws Exception {
        RecordingSink sink = run(new FailingLlm(), "fail please");

        validate(sink);
        assertEquals("error", sink.types().get(sink.types().size() - 1));
    }

    /** 契约必须声明当前 ChatService 会发出的全部事件。 */
    @Test
    void contractDeclaresAllEmittedEventTypes() throws Exception {
        Set<String> declared = new HashSet<>();
        contract.path("events").fieldNames().forEachRemaining(declared::add);
        Set<String> expected = Set.of("connected", "thinking", "step", "tool_call",
                "token", "progress", "complete", "error");
        assertEquals(expected, declared);
    }

    private RecordingSink run(LlmClient llm, String message) throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("contract-" + System.nanoTime() + ".db").toString());
        properties.setSettingsPath(temp.resolve("contract-settings.json").toString());
        properties.setWorkDir(temp.resolve("workspace").toString());

        SqliteStore store = new SqliteStore(properties, mapper);
        store.init();
        LlmSettingsStore settings = new LlmSettingsStore(properties, mapper);
        settings.init();
        LlmConfigStore configStore = new LlmConfigStore(properties, settings);
        configStore.init();
        LlmModelService models = new LlmModelService(configStore, store, llm, settings);
        ToolRegistry registry = new ToolRegistry(List.of(new TimeTool()), mapper);
        ChatService service = new ChatService(store, registry, llm, properties, new StreamRegistry(), models);

        RecordingSink sink = new RecordingSink();
        service.run(null, message, "general", sink);
        return sink;
    }

    private void validate(RecordingSink sink) {
        List<Event> events = sink.events;
        assertFalse(events.isEmpty(), "no events emitted");

        // 1. connected 必须是首个事件
        assertEquals("connected", events.get(0).type(), "first event must be connected");

        // 2. 终止事件唯一且位于末尾
        long terminals = events.stream()
                .filter(event -> "complete".equals(event.type()) || "error".equals(event.type()))
                .count();
        assertEquals(1, terminals, "exactly one terminal event expected");
        String lastType = events.get(events.size() - 1).type();
        assertTrue("complete".equals(lastType) || "error".equals(lastType), "terminal must be last: " + lastType);

        // 3. 事件名与字段类型必须符合契约
        JsonNode declared = contract.path("events");
        for (Event event : events) {
            JsonNode definition = declared.path(event.type());
            assertFalse(definition.isMissingNode(), "event not declared in contract: " + event.type());
            validateData(event, definition.path("data"));
        }

        // 4. 同 id 的 tool_call(running) 先于 done/error
        Map<String, Integer> runningIndex = new HashMap<>();
        for (int i = 0; i < events.size(); i++) {
            Event event = events.get(i);
            if (!"tool_call".equals(event.type())) {
                continue;
            }
            Map<?, ?> data = (Map<?, ?>) event.data();
            String id = String.valueOf(data.get("id"));
            String status = String.valueOf(data.get("status"));
            if ("running".equals(status)) {
                runningIndex.put(id, i);
            } else {
                Integer started = runningIndex.get(id);
                assertTrue(started != null && started < i,
                        "tool_call " + id + " finished before running, index " + i);
            }
        }
    }

    private void validateData(Event event, JsonNode template) {
        assertTrue(event.data() instanceof Map<?, ?>, event.type() + " data must be an object");
        Map<?, ?> data = (Map<?, ?>) event.data();
        Iterator<Map.Entry<String, JsonNode>> fields = template.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String key = field.getKey();
            String rule = field.getValue().asText();
            boolean optional = rule.contains("optional");
            if (!optional) {
                assertTrue(data.containsKey(key), event.type() + " missing required field: " + key);
            }
            Object value = data.get(key);
            if (value == null) {
                assertTrue(optional, event.type() + "." + key + " must not be null");
                continue;
            }
            String ruleType = rule.split("[ (]")[0];
            if (ruleType.contains("|")) {
                assertTrue(value instanceof String, event.type() + "." + key + " must be a string");
                assertTrue(Set.of(ruleType.split("\\|")).contains(value),
                        event.type() + "." + key + " has unexpected status: " + value);
            } else if ("string".equals(ruleType)) {
                assertTrue(value instanceof String, event.type() + "." + key + " must be a string");
            } else if ("boolean".equals(ruleType)) {
                assertTrue(value instanceof Boolean, event.type() + "." + key + " must be a boolean");
            } else if ("integer".equals(ruleType)) {
                assertTrue(value instanceof Number, event.type() + "." + key + " must be a number");
            }
        }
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
        private final List<Event> events = new ArrayList<>();

        @Override
        public void event(String type, Object data) {
            events.add(new Event(type, data));
        }

        @Override
        public void complete() {
        }

        List<String> types() {
            List<String> types = new ArrayList<>();
            for (Event event : events) {
                types.add(event.type());
            }
            return types;
        }
    }

    private record Event(String type, Object data) {
    }
}
