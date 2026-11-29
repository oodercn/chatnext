package net.ooder.chatnext.model;

/**
 * LLM connection settings. Stored as plaintext JSON by design (local single-user MVP).
 */
public record LlmSettings(
        String provider,
        String baseUrl,
        String apiKey,
        String model,
        Double temperature
) {

    public LlmSettings {
        provider = (provider == null || provider.isBlank()) ? "ollama" : provider.trim();
        baseUrl = (baseUrl == null || baseUrl.isBlank()) ? "http://localhost:11434/v1" : baseUrl.trim();
        apiKey = apiKey == null ? "" : apiKey.trim();
        model = (model == null || model.isBlank()) ? "qwen2.5:7b" : model.trim();
        temperature = temperature == null ? 0.2d : temperature;
    }

    public static LlmSettings defaults() {
        return new LlmSettings("ollama", "http://localhost:11434/v1", "", "qwen2.5:7b", 0.2d);
    }

    public String endpoint() {
        String base = baseUrl;
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/chat/completions")) {
            return base;
        }
        if (base.endsWith("/v1")) {
            return base + "/chat/completions";
        }
        return base + "/v1/chat/completions";
    }

    public LlmSettings withApiKey(String newApiKey) {
        return new LlmSettings(provider, baseUrl, newApiKey, model, temperature);
    }

    public LlmSettings masked() {
        String masked = (apiKey == null || apiKey.isBlank()) ? "" : "********";
        return new LlmSettings(provider, baseUrl, masked, model, temperature);
    }
}
