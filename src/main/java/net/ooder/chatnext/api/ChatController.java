package net.ooder.chatnext.api;

import net.ooder.chatnext.model.AgentInfo;
import net.ooder.chatnext.model.Conversation;
import net.ooder.chatnext.model.Message;
import net.ooder.chatnext.model.StoredEvent;
import net.ooder.chatnext.model.ToolInfo;
import net.ooder.chatnext.service.ChatService;
import net.ooder.chatnext.service.StreamRegistry;
import net.ooder.chatnext.service.ToolRegistry;
import net.ooder.chatnext.store.LlmSettingsStore;
import net.ooder.chatnext.store.SqliteStore;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;
    private final SqliteStore store;
    private final ToolRegistry tools;
    private final LlmSettingsStore settingsStore;
    private final StreamRegistry streams;
    private final net.ooder.chatnext.service.LlmModelService modelService;
    private final net.ooder.chatnext.service.AttachmentService attachments;

    public ChatController(ChatService chatService, SqliteStore store, ToolRegistry tools,
                          LlmSettingsStore settingsStore, StreamRegistry streams,
                          net.ooder.chatnext.service.LlmModelService modelService,
                          net.ooder.chatnext.service.AttachmentService attachments) {
        this.chatService = chatService;
        this.store = store;
        this.tools = tools;
        this.settingsStore = settingsStore;
        this.streams = streams;
        this.modelService = modelService;
        this.attachments = attachments;
    }

    @PostMapping("/conversations")
    public Conversation createConversation(@RequestBody(required = false) CreateConversationRequest request) {
        String title = request == null ? null : request.title();
        return store.createConversation(title);
    }

    @GetMapping("/conversations")
    public List<Conversation> conversations() {
        return store.listConversations();
    }

    @GetMapping("/conversations/search")
    public List<Conversation> search(@RequestParam(required = false) String q) {
        return store.searchConversations(q);
    }

    @GetMapping("/conversations/trash")
    public List<Conversation> trash() {
        return store.listDeletedConversations();
    }

    @PutMapping("/conversations/{id}/title")
    public Map<String, Object> rename(@PathVariable String id, @RequestBody Map<String, String> body) {
        String title = body == null ? null : body.get("title");
        if (!store.renameConversation(id, title)) {
            throw new IllegalArgumentException("conversation not found: " + id);
        }
        return Map.of("ok", true, "id", id);
    }

    @DeleteMapping("/conversations/{id}")
    public Map<String, Object> delete(@PathVariable String id) {
        streams.cancel(id);
        if (!store.softDeleteConversation(id)) {
            throw new IllegalArgumentException("conversation not found: " + id);
        }
        return Map.of("ok", true, "id", id, "deleted", true);
    }

    @PostMapping("/conversations/{id}/restore")
    public Map<String, Object> restore(@PathVariable String id) {
        if (!store.restoreConversation(id)) {
            throw new IllegalArgumentException("conversation not found in trash: " + id);
        }
        return Map.of("ok", true, "id", id);
    }

    @DeleteMapping("/conversations/{id}/purge")
    public Map<String, Object> purge(@PathVariable String id) {
        streams.cancel(id);
        store.deleteConversation(id);
        attachments.deleteByConversation(id);
        return Map.of("ok", true, "id", id);
    }

    @GetMapping("/conversations/{id}/events/page")
    public Map<String, Object> eventsPage(@PathVariable String id,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        int safeSize = Math.max(1, Math.min(size, 200));
        int safePage = Math.max(0, page);
        return Map.of(
                "events", store.listEvents(id, safePage * safeSize, safeSize),
                "total", store.countEvents(id),
                "page", safePage,
                "size", safeSize);
    }

    @GetMapping("/conversations/{id}/export")
    public ResponseEntity<String> export(@PathVariable String id) {
        Conversation conversation = store.getConversation(id);
        if (conversation == null) {
            throw new IllegalArgumentException("conversation not found: " + id);
        }
        String markdown = toMarkdown(conversation);
        String fileName = URLEncoder.encode(conversation.title(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + fileName + ".md")
                .contentType(MediaType.parseMediaType("text/markdown; charset=UTF-8"))
                .body(markdown);
    }

    private String toMarkdown(Conversation conversation) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault());
        StringBuilder md = new StringBuilder("# ").append(conversation.title()).append("\n\n");
        md.append("- 会话 ID: ").append(conversation.id()).append("\n");
        md.append("- 创建时间: ").append(formatter.format(Instant.ofEpochMilli(conversation.createdAt()))).append("\n");
        md.append("- 更新时间: ").append(formatter.format(Instant.ofEpochMilli(conversation.updatedAt()))).append("\n\n---\n\n");
        for (Message message : store.listMessages(conversation.id(), 10000)) {
            md.append("## ").append("user".equals(message.role()) ? "用户" : "助手").append("\n\n")
                    .append(message.content()).append("\n\n");
        }
        List<StoredEvent> events = store.listEvents(conversation.id(), 0, 1000);
        if (!events.isEmpty()) {
            md.append("---\n\n## 任务事件\n\n");
            for (StoredEvent event : events) {
                String data = String.valueOf(event.data());
                if (data.length() > 200) {
                    data = data.substring(0, 200) + "…";
                }
                md.append("- `").append(event.type()).append("` ").append(data).append("\n");
            }
        }
        return md.toString();
    }

    @GetMapping("/conversations/{id}/messages")
    public List<Message> messages(@PathVariable String id) {
        return store.listMessages(id, 500);
    }

    @GetMapping("/conversations/{id}/events")
    public List<StoredEvent> events(@PathVariable String id) {
        return store.listEvents(id, 500);
    }

    /** 会话级模型切换；modelId 为空表示恢复默认模型。 */
    @org.springframework.web.bind.annotation.PutMapping("/conversations/{id}/model")
    public Map<String, Object> switchModel(@PathVariable String id, @RequestBody Map<String, String> body) {
        String modelId = body == null ? null : body.get("modelId");
        modelService.bindConversation(id, modelId);
        return Map.of("ok", true, "conversationId", id, "modelId", modelId == null ? "" : modelId);
    }

    @GetMapping("/conversations/{id}/model")
    public Map<String, Object> conversationModel(@PathVariable String id) {
        String modelId = modelService.conversationModel(id);
        return Map.of("conversationId", id, "modelId", modelId == null ? "" : modelId);
    }

    @GetMapping("/agents")
    public List<AgentInfo> agents() {
        return chatService.agents();
    }

    @GetMapping("/tools")
    public List<ToolInfo> tools() {
        return tools.list();
    }

    @GetMapping("/models")
    public List<Map<String, Object>> models() {
        var settings = settingsStore.get();
        return List.of(Map.of(
                "id", settings.model(),
                "name", settings.model(),
                "provider", settings.provider(),
                "active", true));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam(required = false) String conversationId,
                             @RequestParam String message,
                             @RequestParam(required = false, defaultValue = "general") String agentId) {
        return chatService.stream(conversationId, message, agentId);
    }

    @PostMapping(value = "/stream", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamPost(@RequestBody SendMessageRequest request) {
        List<String> attachmentIds = request.attachmentIds() == null ? List.of() : request.attachmentIds();
        return chatService.stream(request.conversationId(), request.message(), request.agentId(),
                attachments.contexts(attachmentIds));
    }

    @PostMapping("/stop")
    public Map<String, Object> stop(@RequestBody StopRequest request) {
        streams.cancel(request.conversationId());
        return Map.of("ok", true);
    }

    @PostMapping("/confirm")
    public Map<String, Object> confirm(@RequestBody(required = false) Map<String, Object> request) {
        return Map.of("ok", true, "message", "confirm is reserved for the MVP");
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        String version = ChatController.class.getPackage().getImplementationVersion();
        return Map.of("ok", true, "service", "chatnext", "version", version == null ? "dev" : version);
    }

    public record CreateConversationRequest(String title) {
    }

    public record SendMessageRequest(String conversationId, String message, String agentId,
                                     List<String> attachmentIds) {
    }

    public record StopRequest(String conversationId) {
    }
}
