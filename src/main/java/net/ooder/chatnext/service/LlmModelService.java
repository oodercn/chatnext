package net.ooder.chatnext.service;

import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.LlmModel;
import net.ooder.chatnext.model.LlmProvider;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.store.LlmConfigStore;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 多模型配置：CRUD、解析与会话绑定。
 *
 * <p>解析顺序：显式 modelId → 会话绑定 → 默认模型（id=default）→ 第一个启用模型 → 旧单配置。</p>
 */
@Service
public class LlmModelService {

    private static final String MASK = "********";

    private final LlmConfigStore store;
    private final SqliteStore conversations;
    private final LlmClient llmClient;
    private final LlmSettingsStore legacyStore;

    public LlmModelService(LlmConfigStore store, SqliteStore conversations, LlmClient llmClient,
                           LlmSettingsStore legacyStore) {
        this.store = store;
        this.conversations = conversations;
        this.llmClient = llmClient;
        this.legacyStore = legacyStore;
    }

    /** 解析后的模型，可直接转换为 LLM 客户端配置。 */
    public record ResolvedModel(String providerId, String modelId, String providerType,
                                String modelName, String baseUrl, String apiKey, double temperature) {

        public LlmSettings toSettings() {
            return new LlmSettings(providerType, baseUrl, apiKey, modelName, temperature);
        }
    }

    /* ==================== 查询 ==================== */

    public List<Map<String, Object>> providerViews() {
        return store.providers().stream().map(this::providerView).toList();
    }

    public List<Map<String, Object>> modelViews() {
        return store.models().stream().map(this::modelView).toList();
    }

    public Optional<LlmModel> model(String id) {
        return store.model(id);
    }

    public String conversationModel(String conversationId) {
        return store.conversationModel(conversationId);
    }

    /* ==================== CRUD ==================== */

    public Map<String, Object> createProvider(String name, String type, String baseUrl, String apiKey, Boolean enabled) {
        if (isBlank(name) || isBlank(baseUrl)) {
            throw new IllegalArgumentException("name and baseUrl are required");
        }
        long now = System.currentTimeMillis();
        LlmProvider provider = new LlmProvider(LlmConfigStore.newId(), name.trim(),
                isBlank(type) ? "ollama" : type.trim(), baseUrl.trim(),
                apiKey == null ? "" : apiKey, enabled == null || enabled, now, now);
        store.createProvider(provider);
        return providerView(provider);
    }

    public Map<String, Object> updateProvider(String id, String name, String type, String baseUrl,
                                              String apiKey, Boolean enabled) {
        LlmProvider current = store.provider(id)
                .orElseThrow(() -> new IllegalArgumentException("provider not found: " + id));
        String key = (apiKey == null || apiKey.isBlank() || MASK.equals(apiKey)) ? current.apiKey() : apiKey;
        LlmProvider updated = new LlmProvider(id,
                isBlank(name) ? current.name() : name.trim(),
                isBlank(type) ? current.type() : type.trim(),
                isBlank(baseUrl) ? current.baseUrl() : baseUrl.trim(),
                key, enabled == null ? current.enabled() : enabled,
                current.createdAt(), System.currentTimeMillis());
        store.updateProvider(updated);
        return providerView(updated);
    }

    public void deleteProvider(String id) {
        store.deleteProvider(id);
    }

    public Map<String, Object> createModel(String providerId, String name, String displayName,
                                           Double temperature, Integer maxTokens, Boolean enabled) {
        if (isBlank(providerId) || isBlank(name)) {
            throw new IllegalArgumentException("providerId and name are required");
        }
        store.provider(providerId)
                .orElseThrow(() -> new IllegalArgumentException("provider not found: " + providerId));
        long now = System.currentTimeMillis();
        LlmModel model = new LlmModel(LlmConfigStore.newId(), providerId, name.trim(),
                isBlank(displayName) ? name.trim() : displayName.trim(),
                clampTemperature(temperature), maxTokens == null ? 0 : Math.max(0, maxTokens),
                enabled == null || enabled, now, now);
        store.createModel(model);
        return modelView(model);
    }

    public Map<String, Object> updateModel(String id, String providerId, String name, String displayName,
                                           Double temperature, Integer maxTokens, Boolean enabled) {
        LlmModel current = store.model(id)
                .orElseThrow(() -> new IllegalArgumentException("model not found: " + id));
        String targetProvider = isBlank(providerId) ? current.providerId() : providerId;
        store.provider(targetProvider)
                .orElseThrow(() -> new IllegalArgumentException("provider not found: " + targetProvider));
        LlmModel updated = new LlmModel(id, targetProvider,
                isBlank(name) ? current.name() : name.trim(),
                isBlank(displayName) ? current.displayName() : displayName.trim(),
                temperature == null ? current.temperature() : clampTemperature(temperature),
                maxTokens == null ? current.maxTokens() : Math.max(0, maxTokens),
                enabled == null ? current.enabled() : enabled,
                current.createdAt(), System.currentTimeMillis());
        store.updateModel(updated);
        return modelView(updated);
    }

    public void deleteModel(String id) {
        store.deleteModel(id);
    }

    /* ==================== 会话绑定 ==================== */

    public void bindConversation(String conversationId, String modelId) {
        if (conversations.getConversation(conversationId) == null) {
            throw new IllegalArgumentException("conversation not found: " + conversationId);
        }
        if (!isBlank(modelId)) {
            LlmModel model = store.model(modelId)
                    .orElseThrow(() -> new IllegalArgumentException("model not found: " + modelId));
            if (!model.enabled()) {
                throw new IllegalArgumentException("model is disabled: " + modelId);
            }
        }
        store.setConversationModel(conversationId, modelId);
    }

    /* ==================== 解析 ==================== */

    public ResolvedModel resolve(String conversationId, String explicitModelId) {
        LlmModel model = firstEnabled(explicitModelId)
                .or(() -> firstEnabled(store.conversationModel(conversationId)))
                .or(() -> firstEnabled("default"))
                .or(() -> store.models().stream().filter(LlmModel::enabled).findFirst())
                .orElse(null);
        if (model == null) {
            LlmSettings legacy = legacySettings();
            return new ResolvedModel("legacy", "legacy", legacy.provider(), legacy.model(),
                    legacy.baseUrl(), legacy.apiKey(), legacy.temperature());
        }
        LlmProvider provider = store.provider(model.providerId()).orElse(null);
        if (provider == null) {
            LlmSettings legacy = legacySettings();
            return new ResolvedModel("legacy", model.id(), legacy.provider(), model.name(),
                    legacy.baseUrl(), legacy.apiKey(), model.temperature());
        }
        return new ResolvedModel(provider.id(), model.id(), provider.type(), model.name(),
                provider.baseUrl(), provider.apiKey(), model.temperature());
    }

    private Optional<LlmModel> firstEnabled(String id) {
        if (isBlank(id)) {
            return Optional.empty();
        }
        return store.model(id).filter(LlmModel::enabled);
    }

    public LlmClient.LlmTestResult test(String modelId) {
        ResolvedModel resolved = resolve(null, modelId);
        return llmClient.test(resolved.toSettings());
    }

    /* ==================== 旧配置兼容 ==================== */

    /** 把指定模型设为全局默认（完整前端 ModelPicker 的全局切换语义）。 */
    public void makeDefault(String modelId) {
        LlmModel model = store.model(modelId)
                .orElseThrow(() -> new IllegalArgumentException("model not found: " + modelId));
        LlmProvider provider = store.provider(model.providerId())
                .orElseThrow(() -> new IllegalArgumentException("provider not found: " + model.providerId()));
        syncLegacy(new LlmSettings(provider.type(), provider.baseUrl(), provider.apiKey(),
                model.name(), model.temperature()));
    }

    public void syncLegacy(LlmSettings settings) {
        long now = System.currentTimeMillis();
        LlmProvider provider = store.provider("default")
                .map(current -> new LlmProvider("default", current.name(), settings.provider(),
                        settings.baseUrl(), settings.apiKey(), true, current.createdAt(), now))
                .orElseGet(() -> new LlmProvider("default", "默认供应商", settings.provider(),
                        settings.baseUrl(), settings.apiKey(), true, now, now));
        if (store.provider("default").isPresent()) {
            store.updateProvider(provider);
        } else {
            store.createProvider(provider);
        }
        LlmModel model = store.model("default")
                .map(current -> new LlmModel("default", "default", settings.model(), settings.model(),
                        settings.temperature(), current.maxTokens(), true, current.createdAt(), now))
                .orElseGet(() -> new LlmModel("default", "default", settings.model(), settings.model(),
                        settings.temperature(), 0, true, now, now));
        if (store.model("default").isPresent()) {
            store.updateModel(model);
        } else {
            store.createModel(model);
        }
    }

    private LlmSettings legacySettings() {
        return legacyStore.get();
    }

    /* ==================== 视图 ==================== */

    public Map<String, Object> providerView(LlmProvider provider) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", provider.id());
        value.put("name", provider.name());
        value.put("type", provider.type());
        value.put("baseUrl", provider.baseUrl());
        value.put("apiKey", provider.apiKey().isBlank() ? "" : MASK);
        value.put("hasApiKey", !provider.apiKey().isBlank());
        value.put("enabled", provider.enabled());
        value.put("createdAt", provider.createdAt());
        value.put("updatedAt", provider.updatedAt());
        return value;
    }

    public Map<String, Object> modelView(LlmModel model) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", model.id());
        value.put("providerId", model.providerId());
        value.put("name", model.name());
        value.put("displayName", model.displayName());
        value.put("temperature", model.temperature());
        value.put("maxTokens", model.maxTokens());
        value.put("enabled", model.enabled());
        value.put("createdAt", model.createdAt());
        value.put("updatedAt", model.updatedAt());
        return value;
    }

    private double clampTemperature(Double value) {
        if (value == null) {
            return 0.2;
        }
        return Math.max(0, Math.min(2, value));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
