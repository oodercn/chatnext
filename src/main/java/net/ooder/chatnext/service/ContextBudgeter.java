package net.ooder.chatnext.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 单轮上下文预算：按粗略 token 估算截断历史消息，保留最近对话。
 *
 * <p>估算规则：CJK 字符计 1，其他非空白字符每 4 个计 1，另加每条消息 4 个结构开销。
 * 不依赖具体模型 tokenizer，用于本地 MVP 的保守控制。</p>
 */
public final class ContextBudgeter {

    private static final int MESSAGE_OVERHEAD = 4;
    private static final int OUTPUT_RESERVE = 512;

    private ContextBudgeter() {
    }

    public record Result(List<Map<String, Object>> messages, int dropped, boolean truncated) {
    }

    /**
     * @param systemPrompt 系统提示词，始终保留
     * @param history      历史消息（不含 system），按时间升序
     * @param budget       本轮总预算（含系统提示词与输出预留）
     */
    public static Result apply(String systemPrompt, List<Map<String, Object>> history, int budget) {
        List<Map<String, Object>> result = new ArrayList<>();
        int systemTokens = estimate(systemPrompt) + MESSAGE_OVERHEAD;
        result.add(Map.of("role", "system", "content", systemPrompt == null ? "" : systemPrompt));

        int available = Math.max(256, budget - systemTokens - OUTPUT_RESERVE);
        List<Map<String, Object>> kept = new ArrayList<>();
        int used = 0;
        for (int i = history.size() - 1; i >= 0; i--) {
            Map<String, Object> message = history.get(i);
            String content = String.valueOf(message.getOrDefault("content", ""));
            int tokens = estimate(content) + MESSAGE_OVERHEAD;
            if (used + tokens > available) {
                break;
            }
            kept.add(0, message);
            used += tokens;
        }

        boolean truncated = false;
        if (kept.isEmpty() && !history.isEmpty()) {
            Map<String, Object> last = history.get(history.size() - 1);
            String content = String.valueOf(last.getOrDefault("content", ""));
            String clipped = clip(content, Math.max(64, available - MESSAGE_OVERHEAD));
            kept.add(Map.of("role", last.get("role"), "content", clipped));
            used = estimate(clipped) + MESSAGE_OVERHEAD;
            truncated = !clipped.equals(content);
        }

        result.addAll(kept);
        int dropped = history.size() - kept.size();
        return new Result(result, dropped, truncated || dropped > 0);
    }

    public static int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            if (c >= 0x4E00 && c <= 0x9FFF) {
                cjk++;
            } else {
                other++;
            }
        }
        return cjk + (other + 3) / 4;
    }

    private static String clip(String content, int maxTokens) {
        if (estimate(content) <= maxTokens) {
            return content;
        }
        int limit = Math.max(8, content.length() * maxTokens / Math.max(1, estimate(content)));
        return content.substring(0, Math.min(content.length(), limit)) + "…";
    }
}
