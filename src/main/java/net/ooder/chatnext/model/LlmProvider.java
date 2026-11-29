package net.ooder.chatnext.model;

/** LLM 供应商配置。 */
public record LlmProvider(
        String id,
        String name,
        String type,
        String baseUrl,
        String apiKey,
        boolean enabled,
        long createdAt,
        long updatedAt) {
}
