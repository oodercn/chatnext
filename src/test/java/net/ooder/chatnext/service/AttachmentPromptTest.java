package net.ooder.chatnext.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.Conversation;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.store.LlmConfigStore;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttachmentPromptTest {

    @TempDir
    Path temp;

    @Test
    void injectsAttachmentIntoPromptButStoresOriginalMessage() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("chatnext.db").toString());
        properties.setSettingsPath(temp.resolve("llm-settings.json").toString());
        properties.setWorkDir(temp.resolve("workspace").toString());

        ObjectMapper mapper = new ObjectMapper();
        SqliteStore store = new SqliteStore(properties, mapper);
        store.init();
        LlmSettingsStore legacy = new LlmSettingsStore(properties, mapper);
        legacy.init();
        LlmConfigStore config = new LlmConfigStore(properties, legacy);
        config.init();
        CapturingLlm llm = new CapturingLlm();
        LlmModelService models = new LlmModelService(config, store, llm, legacy);
        models.init();

        ChatService service = new ChatService(store, new ToolRegistry(List.of(), mapper), llm,
                properties, new StreamRegistry(), models);
        service.run(null, "看看附件", "general",
                List.of(new AttachmentService.AttachmentContext("a.txt", "附件正文")),
                new NoopSink());

        String userContent = String.valueOf(llm.lastUserContent);
        assertTrue(userContent.contains("看看附件"), userContent);
        assertTrue(userContent.contains("附件正文"), userContent);

        Conversation conversation = store.listConversations().get(0);
        assertEquals("看看附件", store.listMessages(conversation.id(), 10).get(0).content());
    }

    private static final class NoopSink implements ChatEventSink {
        @Override
        public void event(String type, Object data) {
        }

        @Override
        public void complete() {
        }
    }

    private static final class CapturingLlm implements LlmClient {
        String lastUserContent;

        @Override
        public LlmResult chatStream(LlmSettings settings, List<Map<String, Object>> messages,
                                    List<Map<String, Object>> tools, LlmListener listener) {
            for (int i = messages.size() - 1; i >= 0; i--) {
                if ("user".equals(messages.get(i).get("role"))) {
                    lastUserContent = String.valueOf(messages.get(i).get("content"));
                    break;
                }
            }
            listener.onToken("ok");
            return new LlmResult("ok", List.of());
        }

        @Override
        public LlmTestResult test(LlmSettings settings) {
            return new LlmTestResult(true, "ok");
        }
    }
}
