package net.ooder.chatnext.api;

import net.ooder.chatnext.model.AgentInfo;
import net.ooder.chatnext.model.Conversation;
import net.ooder.chatnext.model.LlmSettings;
import net.ooder.chatnext.model.Message;
import net.ooder.chatnext.service.AttachmentService;
import net.ooder.chatnext.service.ChatService;
import net.ooder.chatnext.service.StreamRegistry;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal compatibility layer for the full chatnext frontend.
 *
 * <p>The upstream chatnext UI talks to /api/studio/chat/** and /api/v1/auth/**.
 * That backend is a large Studio service; this controller implements only the
 * subset needed for the OSS single-user MVP. Data comes from the local SQLite
 * store and LLM settings; unsupported business endpoints return small mock
 * payloads so the UI keeps rendering.</p>
 */
@RestController
public class StudioCompatController {

    private final ChatService chatService;
    private final SqliteStore store;
    private final LlmSettingsStore settingsStore;
    private final StreamRegistry streams;
    private final net.ooder.chatnext.service.LlmModelService modelService;
    private final net.ooder.chatnext.service.AttachmentService attachmentsService;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public StudioCompatController(ChatService chatService, SqliteStore store,
                                  LlmSettingsStore settingsStore, StreamRegistry streams,
                                  net.ooder.chatnext.service.LlmModelService modelService,
                                  net.ooder.chatnext.service.AttachmentService attachmentsService,
                                  com.fasterxml.jackson.databind.ObjectMapper mapper) {
        this.chatService = chatService;
        this.store = store;
        this.settingsStore = settingsStore;
        this.streams = streams;
        this.modelService = modelService;
        this.attachmentsService = attachmentsService;
        this.mapper = mapper;
    }

    /* ==================== auth ==================== */

    @GetMapping("/api/v1/auth/capabilities")
    public Map<String, Object> capabilities() {
        return Map.of("success", true, "data",
                Map.of("ssoEnabled", false, "passwordLoginEnabled", true));
    }

    @GetMapping("/api/v1/auth/session")
    public Map<String, Object> session() {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("authenticated", true);
        user.put("userId", "local");
        user.put("account", "local");
        user.put("name", "本地用户");
        user.put("role", "admin");
        user.put("mobile", "");
        return Map.of("success", true, "data", user);
    }

    @PostMapping("/api/v1/auth/logout")
    public Map<String, Object> logout() {
        return Map.of("success", true);
    }

    @GetMapping("/api/studio/authz/me")
    public Map<String, Object> authzMe() {
        return Map.of("success", true, "data",
                Map.of("grants", List.of(), "permissions", List.of("*")));
    }

    /* ==================== boot helpers ==================== */

    @GetMapping("/api/studio/chat/entries")
    public Map<String, Object> entries() {
        return Map.of("success", true, "entries", List.of(Map.of(
                "profile", "chat-agent",
                "domainKey", "chat",
                "label", "通用",
                "allowed", true)));
    }

    @GetMapping(value = "/api/studio/chat/profile.js", produces = "application/javascript;charset=UTF-8")
    public String profileJs() {
        return "/* chatnext OSS: profile is served statically from /RAD/chatnext/profiles */\n";
    }

    /* ==================== conversations ==================== */

    @GetMapping("/api/studio/chat/conversations/worklist")
    public Map<String, Object> worklist() {
        List<Conversation> all = store.listConversations();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Conversation conversation : all) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("conversationId", conversation.id());
            item.put("title", conversation.title());
            item.put("state", "idle");
            item.put("bucket", "active");
            item.put("lastMessageAt", conversation.updatedAt());
            item.put("createdAt", conversation.createdAt());
            item.put("unreadMessages", 0);
            item.put("unreadEvents", 0);
            item.put("processDefId", "");
            item.put("processInstId", "");
            item.put("mineRole", "owner");
            item.put("availableOperations", List.of("rename", "delete"));
            item.put("canDelete", true);
            item.put("lastEventSummary", "");
            item.put("participantNames", List.of());
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("view", "ALL");
        result.put("total", items.size());
        result.put("buckets", Map.of("todo", 0, "active", items.size(), "draft", 0, "history", 0));
        result.put("conversations", items);
        return result;
    }

    @PostMapping("/api/studio/chat/createConversation")
    public Map<String, Object> createConversation(@RequestBody(required = false) Map<String, Object> body) {
        String title = body == null ? null : stringValue(body.get("title"));
        Conversation conversation = store.createConversation(title);
        return Map.of("success", true, "conversation", Map.of(
                "conversationId", conversation.id(),
                "title", conversation.title()));
    }

    @DeleteMapping("/api/studio/chat/conversations/{id}")
    public Map<String, Object> deleteConversation(@PathVariable String id) {
        store.deleteConversation(id);
        return Map.of("success", true);
    }

    @PutMapping("/api/studio/chat/conversations/{id}/rename")
    public Map<String, Object> renameConversation(@PathVariable String id,
                                                  @RequestBody(required = false) Map<String, Object> body) {
        String title = body == null ? null : stringValue(body.get("title"));
        if (title != null && !title.isBlank()) {
            store.touchConversation(id, title);
        }
        return Map.of("success", true);
    }

    @PostMapping("/api/studio/chat/conversations/{id}/read")
    public Map<String, Object> markRead(@PathVariable String id) {
        return Map.of("success", true);
    }

    @GetMapping("/api/studio/chat/conversations/{id}/messages")
    public Map<String, Object> messages(@PathVariable String id,
                                        @RequestParam(required = false, defaultValue = "50") int limit,
                                        @RequestParam(required = false, defaultValue = "0") int offset) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        List<Message> messages = store.listMessages(id, safeLimit);
        List<Map<String, Object>> items = new ArrayList<>();
        int skipped = 0;
        for (Message message : messages) {
            if (skipped++ < Math.max(0, offset)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("messageId", message.id());
            item.put("role", message.role());
            item.put("content", message.content());
            item.put("toolCalls", List.of());
            item.put("usage", Map.of());
            item.put("senderUserId", "local");
            item.put("senderName", "本地用户");
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("messages", items);
        result.put("pendingHumanGates", List.of());
        return result;
    }

    /* ==================== models / agents ==================== */

    @GetMapping("/api/studio/chat/models")
    public Map<String, Object> models() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> model : modelService.modelViews()) {
            if (Boolean.FALSE.equals(model.get("enabled"))) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", model.get("id"));
            item.put("name", model.get("displayName"));
            item.put("provider", model.get("providerId"));
            item.put("contextLength", 32768);
            item.put("available", true);
            list.add(item);
        }
        String current = modelService.resolve(null, null).modelId();
        return Map.of("success", true, "currentModel", current == null ? "" : current, "models", list);
    }

    @PostMapping("/api/studio/chat/models/switch")
    public Map<String, Object> switchModel(@RequestBody(required = false) Map<String, Object> body) {
        String modelId = body == null ? null : stringValue(body.get("modelId"));
        String conversationId = body == null ? null : stringValue(body.get("conversationId"));
        if (modelId == null || modelId.isBlank()) {
            return Map.of("success", false, "message", "modelId is required");
        }
        if (conversationId != null && !conversationId.isBlank()) {
            modelService.bindConversation(conversationId, modelId);
        } else {
            modelService.makeDefault(modelId);
        }
        return Map.of("success", true, "currentModel", modelId);
    }

    @GetMapping("/api/studio/a2a/agents")
    public Map<String, Object> agents() {
        List<Map<String, Object>> items = agentItems();
        return Map.of("success", true, "agents", items, "viaDirectoryPort", items);
    }

    @GetMapping("/api/studio/a2a/roster")
    public Map<String, Object> roster() {
        return Map.of("success", true, "agents", agentItems());
    }

    /* ==================== stream ==================== */

    @GetMapping(value = "/api/studio/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamGet(@RequestParam(required = false) String content,
                                @RequestParam(required = false) String conversationId,
                                @RequestParam(required = false) String targetAgentId,
                                @RequestParam(required = false) String agentId,
                                @RequestParam(required = false) String contextAttachments) {
        return stream(content, conversationId, firstNonBlank(targetAgentId, agentId),
                attachmentsService.contextsFromJson(contextAttachments, conversationId));
    }

    @PostMapping(value = "/api/studio/chat/stream",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamPost(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        String content = body == null ? null : stringValue(body.get("content"));
        String conversationId = body == null ? null : stringValue(body.get("conversationId"));
        String agentId = body == null ? null
                : firstNonBlank(stringValue(body.get("targetAgentId")), stringValue(body.get("agentId")));
        Object raw = body == null ? null : body.get("contextAttachments");
        if (raw == null && body != null) {
            raw = body.get("attachments");
        }
        String json = raw == null ? null : (raw instanceof String text ? text : mapper.writeValueAsString(raw));
        return stream(content, conversationId, agentId,
                attachmentsService.contextsFromJson(json, conversationId));
    }

    private SseEmitter stream(String content, String conversationId, String agentId) {
        return stream(content, conversationId, agentId, List.of());
    }

    private SseEmitter stream(String content, String conversationId, String agentId,
                              List<AttachmentService.AttachmentContext> attachments) {
        SseEmitter emitter = chatService.stream(conversationId, content, agentId, attachments);
        if (conversationId != null && !conversationId.isBlank()) {
            emitter.onCompletion(() -> streams.cancel(conversationId));
            emitter.onTimeout(() -> streams.cancel(conversationId));
            emitter.onError(error -> streams.cancel(conversationId));
        }
        return emitter;
    }

    /* ==================== mocks for optional business panels ==================== */

    @GetMapping("/api/studio/a2a/messages")
    public Map<String, Object> a2aMessages() {
        return Map.of("success", true, "messages", List.of());
    }

    @GetMapping("/api/studio/chat/artifacts")
    public Map<String, Object> artifacts() {
        return Map.of("success", true, "artifacts", List.of());
    }

    @GetMapping("/api/studio/chat/docview/replay")
    public Map<String, Object> docviewReplay() {
        return Map.of("success", true, "events", List.of());
    }

    @PostMapping("/api/studio/chat/confirm")
    public Map<String, Object> confirm() {
        return Map.of("success", true);
    }

    @PostMapping("/api/studio/chat/human-op")
    public Map<String, Object> humanOp() {
        return Map.of("success", true);
    }

    @PostMapping("/api/studio/chat/checkpoint/{id}")
    public Map<String, Object> checkpoint(@PathVariable String id) {
        return Map.of("success", true);
    }

    @PostMapping("/api/studio/chat/feedback")
    public Map<String, Object> feedback() {
        return Map.of("success", true);
    }

    @GetMapping("/api/studio/chat/feedback/updates")
    public Map<String, Object> feedbackUpdates() {
        return Map.of("success", true, "updates", List.of());
    }

    @PostMapping("/api/studio/chat/doc-command-ack")
    public Map<String, Object> docCommandAck() {
        return Map.of("success", true);
    }

    @PutMapping("/api/studio/chat/conversations/{id}/flow-data")
    public Map<String, Object> flowData(@PathVariable String id) {
        return Map.of("success", true);
    }

    @GetMapping("/api/v1/knowledge/index/health")
    public Map<String, Object> knowledgeHealth() {
        return Map.of("success", true, "data", Map.of("ready", false));
    }

    /* ==================== helpers ==================== */

    private List<Map<String, Object>> agentItems() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (AgentInfo agent : chatService.agents()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("agentId", agent.id());
            item.put("id", agent.id());
            item.put("name", agent.name());
            item.put("role", agent.description());
            items.add(item);
        }
        return items;
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second;
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
