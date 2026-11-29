package net.ooder.chatnext.llm;

import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;

import java.util.List;
import java.util.Map;

public interface LlmClient {

    LlmResult chatStream(LlmSettings settings,
                         List<Map<String, Object>> messages,
                         List<Map<String, Object>> tools,
                         LlmListener listener) throws Exception;

    LlmTestResult test(LlmSettings settings);

    interface LlmListener {
        void onToken(String text);

        void onThinking(String text);
    }

    record LlmTestResult(boolean ok, String message) {
    }
}
