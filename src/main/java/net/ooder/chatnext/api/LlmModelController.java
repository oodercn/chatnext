package net.ooder.chatnext.api;

import net.ooder.chatnext.service.LlmModelService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 多模型配置 CRUD 与连通性测试。 */
@RestController
@RequestMapping("/api/chat/llm")
public class LlmModelController {

    private final LlmModelService models;

    public LlmModelController(LlmModelService models) {
        this.models = models;
    }

    @GetMapping("/providers")
    public Map<String, Object> providers() {
        return Map.of("providers", models.providerViews());
    }

    @PostMapping("/providers")
    public Map<String, Object> createProvider(@RequestBody ProviderRequest request) {
        return models.createProvider(request.name(), request.type(), request.baseUrl(),
                request.apiKey(), request.enabled());
    }

    @PutMapping("/providers/{id}")
    public Map<String, Object> updateProvider(@PathVariable String id, @RequestBody ProviderRequest request) {
        return models.updateProvider(id, request.name(), request.type(), request.baseUrl(),
                request.apiKey(), request.enabled());
    }

    @DeleteMapping("/providers/{id}")
    public Map<String, Object> deleteProvider(@PathVariable String id) {
        models.deleteProvider(id);
        return Map.of("ok", true);
    }

    @GetMapping("/models")
    public Map<String, Object> models() {
        return Map.of("models", models.modelViews());
    }

    @PostMapping("/models")
    public Map<String, Object> createModel(@RequestBody ModelRequest request) {
        return models.createModel(request.providerId(), request.name(), request.displayName(),
                request.temperature(), request.maxTokens(), request.enabled());
    }

    @PutMapping("/models/{id}")
    public Map<String, Object> updateModel(@PathVariable String id, @RequestBody ModelRequest request) {
        return models.updateModel(id, request.providerId(), request.name(), request.displayName(),
                request.temperature(), request.maxTokens(), request.enabled());
    }

    @DeleteMapping("/models/{id}")
    public Map<String, Object> deleteModel(@PathVariable String id) {
        models.deleteModel(id);
        return Map.of("ok", true);
    }

    @PostMapping("/models/{id}/test")
    public Map<String, Object> testModel(@PathVariable String id) {
        var result = models.test(id);
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("ok", result.ok());
        value.put("message", result.message() == null ? "" : result.message());
        return value;
    }

    @GetMapping("/agents")
    public Map<String, Object> agentBindings() {
        return Map.of("bindings", models.agentBindings());
    }

    /** 绑定智能体默认模型；modelId 为空表示清除绑定。 */
    @PutMapping("/agents/{agentId}")
    public Map<String, Object> bindAgent(@PathVariable String agentId, @RequestBody Map<String, String> body) {
        String modelId = body == null ? null : body.get("modelId");
        models.bindAgent(agentId, modelId);
        return Map.of("ok", true, "agentId", agentId, "modelId", modelId == null ? "" : modelId);
    }

    public record ProviderRequest(String name, String type, String baseUrl, String apiKey, Boolean enabled) {
    }

    public record ModelRequest(String providerId, String name, String displayName,
                               Double temperature, Integer maxTokens, Boolean enabled) {
    }
}
