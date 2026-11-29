package net.ooder.chatnext.service;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.LlmModel;
import net.ooder.chatnext.model.LlmProvider;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.store.LlmConfigStore;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import net.ooder.sdk.llm.adapter.MultiLlmAdapterApi;
import net.ooder.sdk.llm.adapter.impl.MultiLlmAdapterApiImpl;
import net.ooder.sdk.llm.adapter.model.FallbackRequest;
import net.ooder.sdk.llm.adapter.model.FallbackResult;
import net.ooder.sdk.llm.adapter.model.ProviderInfo;
import net.ooder.sdk.llm.adapter.model.RouteRequest;
import net.ooder.sdk.llm.adapter.model.RouteResult;
import net.ooder.sdk.llm.model.ModelInfo;
import net.ooder.sdk.llm.pool.LlmPoolManager;
import net.ooder.sdk.llm.pool.LlmRouter;
import net.ooder.sdk.llm.pool.impl.LlmPoolManagerImpl;
import net.ooder.sdk.llm.pool.impl.LlmRouterImpl;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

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

    /** 复用 llm-sdk 的模型池与选路实现，避免在应用层重复造路由。 */
    private final LlmPoolManager pool = new LlmPoolManagerImpl();
    private final LlmRouter router = new LlmRouterImpl(pool);
    private final MultiLlmAdapterApi adapter = new MultiLlmAdapterApiImpl(pool, router);
    private final Set<String> registeredModels = new HashSet<>();

    public LlmModelService(LlmConfigStore store, SqliteStore conversations, LlmClient llmClient,
                           LlmSettingsStore legacyStore) {
        this.store = store;
        this.conversations = conversations;
        this.llmClient = llmClient;
        this.legacyStore = legacyStore;
    }

    @PostConstruct
    public synchronized void init() {
        refreshRegistry();
    }

    /** 把数据库里的 provider/model 同步进 SDK 模型池；CRUD 后调用。 */
    public synchronized void refreshRegistry() {
        Set<String> current = new HashSet<>();
        List<LlmModel> allModels = store.models();
        for (LlmProvider provider : store.providers()) {
            List<ModelInfo> models = new ArrayList<>();
            for (LlmModel model : allModels) {
                if (!provider.id().equals(model.providerId()) || !model.enabled() || !provider.enabled()) {
                    continue;
                }
                ModelInfo info = new ModelInfo();
                info.setModelId(model.id());
                info.setModelName(model.displayName() == null ? model.name() : model.displayName());
                info.setProvider(provider.id());
                info.setEndpoint(provider.baseUrl());
                info.setApiKey(provider.apiKey());
                info.setTemperature(model.temperature());
                if (model.maxTokens() > 0) {
                    info.setMaxTokens(model.maxTokens());
                }
                models.add(info);
                current.add(model.id());
                pool.registerModel(info);
            }
            ProviderInfo providerInfo = new ProviderInfo();
            providerInfo.setProviderId(provider.id());
            providerInfo.setProviderName(provider.name());
            providerInfo.setEndpoint(provider.baseUrl());
            providerInfo.setApiKey(provider.apiKey());
            providerInfo.setSupportedModels(models);
            adapter.registerLLMProvider(providerInfo);
        }
        for (String previous : new ArrayList<>(registeredModels)) {
            if (!current.contains(previous)) {
                pool.unregisterModel(previous);
            }
        }
        registeredModels.clear();
        registeredModels.addAll(current);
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
        refreshRegistry();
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
        refreshRegistry();
        return providerView(updated);
    }

    public void deleteProvider(String id) {
        store.deleteProvider(id);
        refreshRegistry();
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
        refreshRegistry();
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
        refreshRegistry();
        return modelView(updated);
    }

    public void deleteModel(String id) {
        store.deleteModel(id);
        refreshRegistry();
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
        return resolve(conversationId, null, explicitModelId);
    }

    /**
     * 解析顺序：显式模型 → 会话绑定 → 智能体绑定 → SDK 选路 → default → 第一个启用模型 → 旧单配置。
     */
    public ResolvedModel resolve(String conversationId, String agentId, String explicitModelId) {
        LlmModel model = firstEnabled(explicitModelId)
                .or(() -> firstEnabled(store.conversationModel(conversationId)))
                .or(() -> firstEnabled(store.agentModel(agentId)))
                .or(this::routedModel)
                .or(() -> firstEnabled("default"))
                .or(() -> store.models().stream().filter(LlmModel::enabled).findFirst())
                .orElse(null);
        if (model == null) {
            LlmSettings legacy = legacySettings();
            return new ResolvedModel("legacy", "legacy", legacy.provider(), legacy.model(),
                    legacy.baseUrl(), legacy.apiKey(), legacy.temperature());
        }
        return toResolved(model);
    }

    /** 未显式绑定时交给 SDK 路由选择（Provider 顺序 = 数据库顺序）。 */
    private Optional<LlmModel> routedModel() {
        List<String> providers = store.providers().stream()
                .filter(LlmProvider::enabled)
                .map(LlmProvider::id)
                .toList();
        if (providers.isEmpty()) {
            return Optional.empty();
        }
        RouteRequest request = new RouteRequest();
        request.setRequestId(UUID.randomUUID().toString());
        request.setRoutingStrategy("preferred");
        request.setPreferredProviders(providers);
        RouteResult result = adapter.routeRequest(request);
        if (!"SUCCESS".equals(result.getStatus())) {
            return Optional.empty();
        }
        return firstEnabled(result.getSelectedModelId());
    }

    /** 主模型不可用时，通过 SDK fallback 选择备用模型。 */
    public ResolvedModel fallback(ResolvedModel current) {
        if (current == null) {
            return null;
        }
        Set<String> excluded = new HashSet<>();
        for (int attempt = 0; attempt < 5; attempt++) {
            FallbackRequest request = new FallbackRequest();
            request.setRequestId(UUID.randomUUID().toString());
            request.setCurrentProviderId(current.providerId());
            request.setCurrentModelId(current.modelId());
            request.setExcludeProviders(new ArrayList<>(excluded));
            FallbackResult result = adapter.fallbackModel(request);
            if (!result.isSuccess()) {
                return null;
            }
            Optional<LlmModel> fallback = firstEnabled(result.getFallbackModelId());
            if (fallback.isPresent()) {
                return toResolved(fallback.get());
            }
            if (isBlank(result.getFallbackProviderId())) {
                return null;
            }
            excluded.add(result.getFallbackProviderId());
        }
        return null;
    }

    private ResolvedModel toResolved(LlmModel model) {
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

    /* ==================== 智能体绑定 ==================== */

    public List<Map<String, Object>> agentBindings() {
        return store.agentBindings();
    }

    public void bindAgent(String agentId, String modelId) {
        if (isBlank(agentId)) {
            throw new IllegalArgumentException("agentId is required");
        }
        if (!isBlank(modelId)) {
            LlmModel model = store.model(modelId)
                    .orElseThrow(() -> new IllegalArgumentException("model not found: " + modelId));
            if (!model.enabled()) {
                throw new IllegalArgumentException("model is disabled: " + modelId);
            }
        }
        store.setAgentModel(agentId, modelId);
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
