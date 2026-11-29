package net.ooder.chatnext.model;

/** 具体模型配置，归属某个 {@link LlmProvider}。 */
public record LlmModel(
        String id,
        String providerId,
        String name,
        String displayName,
        double temperature,
        int maxTokens,
        boolean enabled,
        long createdAt,
        long updatedAt) {
}
