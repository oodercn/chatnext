package net.ooder.chatnext.model;

import java.util.List;

public record LlmResult(String content, List<ToolCall> toolCalls) {

    public LlmResult {
        content = content == null ? "" : content;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }
}
