package net.ooder.chatnext.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextBudgeterTest {

    @Test
    void keepsRecentHistoryWithinBudget() {
        List<Map<String, Object>> history = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            history.add(Map.of("role", "user", "content", "第" + i + "条消息 " + "内容".repeat(20)));
        }
        int before = history.size();

        ContextBudgeter.Result result = ContextBudgeter.apply("你是助手", history, 200);

        assertTrue(result.dropped() > 0);
        assertEquals(before - result.dropped(), result.messages().size() - 1);
        assertEquals("system", result.messages().get(0).get("role"));
        assertEquals(history.get(before - 1).get("content"),
                result.messages().get(result.messages().size() - 1).get("content"));
    }

    @Test
    void doesNotTruncateWhenWithinBudget() {
        List<Map<String, Object>> history = List.of(
                Map.of("role", "user", "content", "你好"),
                Map.of("role", "assistant", "content", "你好，有什么可以帮你？"));

        ContextBudgeter.Result result = ContextBudgeter.apply("你是助手", history, 8000);

        assertEquals(0, result.dropped());
        assertFalse(result.truncated());
        assertEquals(3, result.messages().size());
    }

    @Test
    void clipsSingleOversizedMessage() {
        String huge = "长".repeat(4000);
        List<Map<String, Object>> history = List.of(Map.of("role", "user", "content", huge));

        ContextBudgeter.Result result = ContextBudgeter.apply("你是助手", history, 600);

        assertTrue(result.truncated());
        assertEquals(2, result.messages().size());
        String content = String.valueOf(result.messages().get(1).get("content"));
        assertTrue(content.endsWith("…"));
        assertTrue(content.length() < huge.length());
    }

    @Test
    void estimatesCjkAndAscii() {
        assertEquals(4, ContextBudgeter.estimate("你好世界"));
        assertEquals(1, ContextBudgeter.estimate("abc"));
        assertEquals(0, ContextBudgeter.estimate(""));
    }
}
