package net.ooder.chatnext.api;

import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.store.LlmSettingsStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/chat/settings")
public class SettingsController {

    private static final String MASK = "********";

    private final LlmSettingsStore settingsStore;
    private final LlmClient llmClient;
    private final net.ooder.chatnext.service.LlmModelService modelService;

    public SettingsController(LlmSettingsStore settingsStore, LlmClient llmClient,
                              net.ooder.chatnext.service.LlmModelService modelService) {
        this.settingsStore = settingsStore;
        this.llmClient = llmClient;
        this.modelService = modelService;
    }

    @GetMapping("/llm")
    public Map<String, Object> get() {
        return view(settingsStore.get());
    }

    @PutMapping("/llm")
    public Map<String, Object> update(@RequestBody LlmSettings request) {
        LlmSettings current = settingsStore.get();
        String apiKey = request.apiKey();
        if (apiKey == null || apiKey.isBlank() || MASK.equals(apiKey)) {
            apiKey = current.apiKey();
        }
        LlmSettings saved = settingsStore.save(new LlmSettings(
                request.provider(), request.baseUrl(), apiKey, request.model(), request.temperature()));
        // 旧单配置接口继续可用：同步为多模型表中的 default 记录
        modelService.syncLegacy(saved);
        return view(saved);
    }

    @PostMapping("/llm/test")
    public Map<String, Object> test(@RequestBody(required = false) LlmSettings request) {
        LlmSettings current = settingsStore.get();
        LlmSettings target = request == null
                ? current
                : new LlmSettings(
                        request.provider() == null || request.provider().isBlank() ? current.provider() : request.provider(),
                        request.baseUrl() == null || request.baseUrl().isBlank() ? current.baseUrl() : request.baseUrl(),
                        request.apiKey() == null || request.apiKey().isBlank() || MASK.equals(request.apiKey())
                                ? current.apiKey() : request.apiKey(),
                        request.model() == null || request.model().isBlank() ? current.model() : request.model(),
                        request.temperature() == null ? current.temperature() : request.temperature());
        LlmClient.LlmTestResult result = llmClient.test(target);
        return Map.of("ok", result.ok(), "message", result.message() == null ? "" : result.message());
    }

    private Map<String, Object> view(LlmSettings settings) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("provider", settings.provider());
        value.put("baseUrl", settings.baseUrl());
        value.put("model", settings.model());
        value.put("temperature", settings.temperature());
        value.put("apiKey", settings.apiKey().isBlank() ? "" : MASK);
        value.put("hasApiKey", !settings.apiKey().isBlank());
        return value;
    }
}
