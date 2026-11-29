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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmModelServiceTest {

    @TempDir
    Path temp;

    private SqliteStore conversations;
    private LlmModelService service;
    private CaptureLlm llm;
    private LlmSettings legacySettings;

    @BeforeEach
    void setUp() throws Exception {
        ChatNextProperties properties = new ChatNextProperties();
        properties.setDbPath(temp.resolve("chatnext.db").toString());
        properties.setSettingsPath(temp.resolve("llm-settings.json").toString());

        ObjectMapper mapper = new ObjectMapper();
        conversations = new SqliteStore(properties, mapper);
        conversations.init();
        LlmSettingsStore legacy = new LlmSettingsStore(properties, mapper);
        legacy.init();
        legacySettings = legacy.get();
        LlmConfigStore config = new LlmConfigStore(properties, legacy);
        config.init();
        llm = new CaptureLlm();
        service = new LlmModelService(config, conversations, llm, legacy);
        service.refreshRegistry();
    }

    @Test
    void seedsDefaultModelFromLegacySettings() {
        var resolved = service.resolve(null, null);
        assertEquals("default", resolved.modelId());
        assertEquals("default", resolved.providerId());
        assertEquals(legacySettings.model(), resolved.modelName());
        assertTrue(service.modelViews().size() >= 1);
    }

    @Test
    void conversationBindingAndExplicitOverride() {
        Map<String, Object> provider = service.createProvider("Ollama 2", "ollama",
                "http://localhost:11434/v1", "", true);
        Map<String, Object> model = service.createModel((String) provider.get("id"), "qwen2.5:7b",
                "Qwen 7B", 0.3, 4096, true);
        String modelId = (String) model.get("id");

        Conversation conversation = conversations.createConversation("模型切换");
        service.bindConversation(conversation.id(), modelId);

        var bound = service.resolve(conversation.id(), null);
        assertEquals(modelId, bound.modelId());
        assertEquals("qwen2.5:7b", bound.modelName());
        assertEquals(0.3, bound.temperature(), 0.001);

        var explicit = service.resolve(conversation.id(), "default");
        assertEquals("default", explicit.modelId());
    }

    @Test
    void masksApiKeyAndTestsSelectedModel() {
        Map<String, Object> provider = service.createProvider("OpenAI", "openai",
                "https://api.openai.com/v1", "sk-secret", true);
        assertEquals("********", provider.get("apiKey"));
        assertEquals(true, provider.get("hasApiKey"));

        Map<String, Object> model = service.createModel((String) provider.get("id"), "gpt-4o-mini",
                "GPT-4o mini", null, null, true);
        var result = service.test((String) model.get("id"));
        assertTrue(result.ok());
        assertEquals("gpt-4o-mini", llm.last.model());
        assertEquals("sk-secret", llm.last.apiKey());
    }

    @Test
    void agentBindingOverridesDefaultButLosesToConversation() {
        Map<String, Object> provider = service.createProvider("Agent 供应商", "ollama",
                "http://localhost:11434/v1", "", true);
        Map<String, Object> model = service.createModel((String) provider.get("id"), "qwen2.5:7b",
                "Qwen 7B", 0.3, null, true);
        String modelId = (String) model.get("id");

        service.bindAgent("general", modelId);
        Conversation conversation = conversations.createConversation("agent 绑定");

        var byAgent = service.resolve(conversation.id(), "general", null);
        assertEquals(modelId, byAgent.modelId());

        var otherAgent = service.resolve(conversation.id(), "example", null);
        assertEquals("default", otherAgent.modelId());

        service.bindConversation(conversation.id(), "default");
        var byConversation = service.resolve(conversation.id(), "general", null);
        assertEquals("default", byConversation.modelId());
    }

    @Test
    void fallbackPicksAnotherProvider() {
        Map<String, Object> provider = service.createProvider("备用", "ollama",
                "http://localhost:11434/v1", "", true);
        Map<String, Object> model = service.createModel((String) provider.get("id"), "qwen2.5:1.5b",
                "Qwen 1.5B", 0.2, null, true);
        service.refreshRegistry();

        var primary = service.resolve(null, null);
        var fallback = service.fallback(primary);
        assertTrue(fallback != null, "expected a fallback model");
        assertEquals((String) model.get("id"), fallback.modelId());
    }

    static class CaptureLlm implements LlmClient {
        LlmSettings last;

        @Override
        public LlmResult chatStream(LlmSettings settings, List<Map<String, Object>> messages,
                                    List<Map<String, Object>> tools, LlmListener listener) {
            return null;
        }

        @Override
        public LlmTestResult test(LlmSettings settings) {
            this.last = settings;
            return new LlmTestResult(true, "ok");
        }
    }
}
