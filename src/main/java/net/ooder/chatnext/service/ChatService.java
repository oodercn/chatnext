package net.ooder.chatnext.service;

import jakarta.annotation.PreDestroy;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.llm.LlmClient;
import net.ooder.chatnext.model.AgentInfo;
import net.ooder.chatnext.model.Conversation;
import net.ooder.chatnext.model.LlmResult;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.model.Message;
import net.ooder.chatnext.model.ToolCall;
import net.ooder.chatnext.store.SqliteStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final Map<String, AgentInfo> AGENTS = Map.of(
            "general", new AgentInfo("general", "通用助手", "通用问答与任务执行，可按需调用工具"),
            "example", new AgentInfo("example", "示例助手", "演示工具调用的示例智能体")
    );

    private static final Map<String, String> SYSTEM_PROMPTS = Map.of(
            "general", "You are chatnext, a helpful assistant. Use the available tools when they help. "
                    + "Answer in the user's language. Never claim a tool result you did not receive.",
            "example", "You are chatnext's example assistant. Demonstrate tool usage clearly. "
                    + "Answer in the user's language. Never claim a tool result you did not receive."
    );

    private final SqliteStore store;
    private final ToolRegistry tools;
    private final LlmClient llm;
    private final ChatNextProperties properties;
    private final StreamRegistry streams;
    private final LlmModelService modelService;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ChatService(SqliteStore store,
                       ToolRegistry tools,
                       LlmClient llm,
                       ChatNextProperties properties,
                       StreamRegistry streams,
                       LlmModelService modelService) {
        this.store = store;
        this.tools = tools;
        this.llm = llm;
        this.properties = properties;
        this.streams = streams;
        this.modelService = modelService;
    }

    public List<AgentInfo> agents() {
        return List.of(AGENTS.get("general"), AGENTS.get("example"));
    }

    public SseEmitter stream(String conversationId, String text, String agentId) {
        return stream(conversationId, text, agentId, List.of());
    }

    public SseEmitter stream(String conversationId, String text, String agentId,
                             List<AttachmentService.AttachmentContext> attachments) {
        SseEmitter emitter = new SseEmitter(properties.getSseTimeoutMs());
        SseEventSink sink = new SseEventSink(emitter);
        executor.submit(() -> {
            try {
                run(conversationId, text, agentId, attachments, sink);
            } catch (SseEventSink.ClientGoneException e) {
                log.debug("client disconnected");
            } catch (Exception e) {
                log.warn("chat stream failed", e);
            }
        });
        return emitter;
    }

    /**
     * Runs one user turn. Public for tests; the SSE wrapper delegates here.
     */
    public void run(String conversationId, String text, String agentId, ChatEventSink sink) {
        run(conversationId, text, agentId, List.of(), sink);
    }

    public void run(String conversationId, String text, String agentId,
                    List<AttachmentService.AttachmentContext> attachments, ChatEventSink sink) {
        try {
            runInternal(conversationId, text, agentId, attachments, sink);
        } catch (SseEventSink.ClientGoneException e) {
            throw e;
        } catch (Exception e) {
            log.warn("chat turn failed", e);
            sink.event("error", Map.of("message", safeMessage(e)));
            sink.complete();
        }
    }

    private void runInternal(String conversationId, String text, String agentId,
                             List<AttachmentService.AttachmentContext> attachments,
                             ChatEventSink sink) throws Exception {
        String userText = text == null ? "" : text.trim();
        if (userText.isEmpty()) {
            sink.event("error", Map.of("message", "message is required"));
            sink.complete();
            return;
        }

        Conversation conversation = resolveConversation(conversationId, userText);
        AtomicBoolean cancelled = streams.register(conversation.id());
        try {
            LlmModelService.ResolvedModel resolved = modelService.resolve(conversation.id(), agentId, null);
            LlmSettings settings = resolved.toSettings();
            Message userMessage = store.addMessage(conversation.id(), "user", userText);
            Map<String, Object> connected = new LinkedHashMap<>();
            connected.put("conversationId", conversation.id());
            connected.put("userMessageId", userMessage.id());
            connected.put("modelId", modelService.conversationModel(conversation.id()));
            connected.put("model", resolved.modelName());
            sink.event("connected", connected);
            store.addEvent(conversation.id(), "connected", connected);

            String system = systemPrompt(agentId);
            List<Map<String, Object>> history = new ArrayList<>();
            for (Message message : store.listMessages(conversation.id(), properties.getMaxHistory())) {
                if ("user".equals(message.role()) || "assistant".equals(message.role())) {
                    history.add(Map.of("role", message.role(), "content", message.content()));
                }
            }
            ContextBudgeter.Result budget = ContextBudgeter.apply(system, history, properties.getTokenBudget());
            if (budget.dropped() > 0) {
                sink.event("progress", Map.of("text", "上下文超出预算，已省略 " + budget.dropped() + " 条历史消息"));
            } else if (budget.truncated()) {
                sink.event("progress", Map.of("text", "上下文超出预算，已截断过长消息"));
            }
            List<Map<String, Object>> messages = new ArrayList<>(budget.messages());
            if (attachments != null && !attachments.isEmpty()) {
                sink.event("progress", Map.of("text", "已附加 " + attachments.size() + " 个文件"));
                String augmented = withAttachments(userText, attachments);
                for (int i = messages.size() - 1; i >= 0; i--) {
                    if ("user".equals(messages.get(i).get("role"))) {
                        messages.set(i, Map.of("role", "user", "content", augmented));
                        break;
                    }
                }
            }

            List<Map<String, Object>> toolDefinitions = tools.openAiTools();
            StringBuilder partial = new StringBuilder();
            String finalContent = "";
            boolean completed = false;
            boolean stopped = false;

            for (int round = 0; round < properties.getMaxToolRounds() && !completed; round++) {
                if (cancelled.get()) {
                    stopped = true;
                    break;
                }
                partial.setLength(0);
                sink.event("progress", Map.of("text", round == 0 ? "正在请求模型" : "正在生成回答"));
                LlmResult result;
                try {
                    result = llm.chatStream(settings, messages, toolDefinitions, listener(sink, cancelled, partial));
                } catch (CancelledException e) {
                    stopped = true;
                    break;
                } catch (Exception e) {
                    // 还没产出任何 token 时，按 SDK 路由尝试备用模型
                    if (partial.length() > 0) {
                        throw e;
                    }
                    LlmModelService.ResolvedModel fallback = modelService.fallback(resolved);
                    if (fallback == null) {
                        throw e;
                    }
                    resolved = fallback;
                    settings = fallback.toSettings();
                    sink.event("progress", Map.of("text", "主模型不可用，已切换 " + fallback.modelName()));
                    result = llm.chatStream(settings, messages, toolDefinitions, listener(sink, cancelled, partial));
                }

                if (result.toolCalls().isEmpty()) {
                    finalContent = result.content().isEmpty() ? partial.toString() : result.content();
                    completed = true;
                    break;
                }

                messages.add(assistantToolCallMessage(result));
                for (ToolCall call : result.toolCalls()) {
                    if (cancelled.get()) {
                        stopped = true;
                        break;
                    }
                    executeTool(conversation.id(), call, messages, sink);
                }
                finalContent = result.content();
                if (stopped) {
                    break;
                }
                sink.event("progress", Map.of("text", "工具执行完成，正在生成回答"));
            }

            if (stopped) {
                finalContent = partial.toString();
                if (finalContent.isBlank()) {
                    finalContent = "已停止。";
                }
            } else if (!completed) {
                finalContent = (finalContent == null ? "" : finalContent + "\n") + "[已达到工具调用轮次上限]";
            }

            Message assistant = store.addMessage(conversation.id(), "assistant", finalContent);
            Map<String, Object> complete = new LinkedHashMap<>();
            complete.put("conversationId", conversation.id());
            complete.put("messageId", assistant.id());
            complete.put("content", finalContent);
            complete.put("stopped", stopped);
            sink.event("complete", complete);
            store.addEvent(conversation.id(), "complete", complete);
            sink.complete();
        } finally {
            streams.unregister(conversation.id(), cancelled);
        }
    }

    private LlmClient.LlmListener listener(ChatEventSink sink, AtomicBoolean cancelled, StringBuilder partial) {
        return new LlmClient.LlmListener() {
            @Override
            public void onToken(String chunk) {
                if (cancelled.get()) {
                    throw new CancelledException();
                }
                if (chunk != null && !chunk.isEmpty()) {
                    partial.append(chunk);
                    sink.event("token", Map.of("text", chunk));
                }
            }

            @Override
            public void onThinking(String chunk) {
                if (cancelled.get()) {
                    throw new CancelledException();
                }
                if (chunk != null && !chunk.isEmpty()) {
                    sink.event("thinking", Map.of("text", chunk));
                }
            }
        };
    }

    private String withAttachments(String userText, List<AttachmentService.AttachmentContext> attachments) {
        StringBuilder value = new StringBuilder(userText).append("\n\n[附件内容]");
        for (AttachmentService.AttachmentContext attachment : attachments) {
            value.append("\n--- ").append(attachment.fileName()).append(" ---\n").append(attachment.text());
        }
        return value.toString();
    }

    private Conversation resolveConversation(String conversationId, String userText) {
        String normalizedId = normalizeConversationId(conversationId);
        Conversation conversation = normalizedId == null ? null : store.getConversation(normalizedId);
        if (conversation == null) {
            return store.createConversation(titleOf(userText));
        }
        if ("New conversation".equals(conversation.title())) {
            store.touchConversation(conversation.id(), titleOf(userText));
            return new Conversation(conversation.id(), titleOf(userText), conversation.createdAt(), System.currentTimeMillis());
        }
        store.touchConversation(conversation.id(), conversation.title());
        return conversation;
    }

    /**
     * Normalizes the incoming conversation id through the Ooder 5.0 context-spi
     * contract (flat addressing, no traversal, ASCII-safe).
     */
    private String normalizeConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return null;
        }
        try {
            return net.ooder.sdk.context.ContextAddress.normalizeToken(conversationId, "conversation");
        } catch (RuntimeException e) {
            log.warn("invalid conversationId ignored: {}", conversationId);
            return null;
        }
    }

    private void executeTool(String conversationId, ToolCall call, List<Map<String, Object>> messages, ChatEventSink sink) {
        String stepId = "tool-" + call.id();
        String resultText;
        String status;
        sink.event("step", Map.of("id", stepId, "title", "调用工具 " + call.name(), "status", "running"));
        Map<String, Object> running = new LinkedHashMap<>();
        running.put("id", call.id());
        running.put("name", call.name());
        running.put("arguments", call.arguments());
        running.put("status", "running");
        sink.event("tool_call", running);
        try {
            resultText = tools.execute(call.name(), call.arguments());
            status = "done";
        } catch (Exception e) {
            resultText = "ERROR: " + safeMessage(e);
            status = "error";
        }
        Map<String, Object> finished = new LinkedHashMap<>();
        finished.put("id", call.id());
        finished.put("name", call.name());
        finished.put("arguments", call.arguments());
        finished.put("status", status);
        finished.put("result", resultText);
        sink.event("tool_call", finished);
        sink.event("step", Map.of("id", stepId, "title", "调用工具 " + call.name(), "status", "done"));
        store.addEvent(conversationId, "tool_call", finished);
        messages.add(Map.of("role", "tool", "tool_call_id", call.id(), "content", resultText));
    }

    private Map<String, Object> assistantToolCallMessage(LlmResult result) {
        List<Map<String, Object>> calls = new ArrayList<>();
        for (ToolCall call : result.toolCalls()) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", call.name());
            function.put("arguments", call.arguments() == null || call.arguments().isBlank() ? "{}" : call.arguments());
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("id", call.id());
            value.put("type", "function");
            value.put("function", function);
            calls.add(value);
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("content", result.content());
        message.put("tool_calls", calls);
        return message;
    }

    private String systemPrompt(String agentId) {
        String key = (agentId == null || agentId.isBlank()) ? "general" : agentId;
        return SYSTEM_PROMPTS.getOrDefault(key, SYSTEM_PROMPTS.get("general"));
    }

    private String titleOf(String text) {
        String normalized = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) {
            return "New conversation";
        }
        return normalized.length() <= 40 ? normalized : normalized.substring(0, 40);
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    private static final class CancelledException extends RuntimeException {
    }
}
