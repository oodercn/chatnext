package net.ooder.chatnext.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.ooder.chatnext.model.AttachmentInfo;
import net.ooder.chatnext.store.AttachmentStore;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 附件上传与解析：TXT / Markdown / PDF。
 *
 * <p>正文落 SQLite，返回给前端的 rawText 会截断，避免 URL 过长。</p>
 */
@Service
public class AttachmentService {

    public static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_TEXT_CHARS = 100_000;
    private static final int MAX_CONTEXT_CHARS = 20_000;
    private static final int RAW_TEXT_RETURN_CHARS = 4_000;

    private final AttachmentStore store;
    private final ObjectMapper mapper;

    public AttachmentService(AttachmentStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    /** 传给模型的最小附件上下文。 */
    public record AttachmentContext(String fileName, String text) {
    }

    public AttachmentInfo upload(String conversationId, String fileName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("file is empty");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("file exceeds 10 MiB: " + bytes.length);
        }
        String format = formatOf(fileName);
        String text = switch (format) {
            case "txt", "md" -> decodeText(bytes);
            case "pdf" -> parsePdf(bytes);
            default -> throw new IllegalArgumentException("unsupported file type: " + fileName
                    + " (only txt, md, pdf)");
        };
        if (text.isBlank()) {
            throw new IllegalArgumentException("no text extracted from: " + fileName);
        }
        if (text.length() > MAX_TEXT_CHARS) {
            text = text.substring(0, MAX_TEXT_CHARS) + "\n...[truncated]";
        }
        return store.save(blankToNull(conversationId), fileName, format, bytes.length, text);
    }

    public List<AttachmentInfo> list(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return List.of();
        }
        return store.list(conversationId);
    }

    public void delete(String id) {
        store.delete(id);
    }

    public void deleteByConversation(String conversationId) {
        store.deleteByConversation(conversationId);
    }

    public List<AttachmentContext> contexts(List<String> ids) {
        List<AttachmentContext> result = new ArrayList<>();
        if (ids == null) {
            return result;
        }
        int budget = MAX_CONTEXT_CHARS;
        for (String id : ids) {
            Optional<AttachmentInfo> info = store.info(id);
            Optional<String> text = store.text(id);
            if (info.isEmpty() || text.isEmpty()) {
                continue;
            }
            String value = clip(text.get(), Math.max(1000, budget));
            budget -= value.length();
            result.add(new AttachmentContext(info.get().fileName(), value));
            if (budget <= 1000) {
                break;
            }
        }
        return result;
    }

    /**
     * 解析完整前端上传的 {@code contextAttachments} JSON（含 rawText），并落库到会话。
     */
    public List<AttachmentContext> contextsFromJson(String json, String conversationId) {
        List<AttachmentContext> result = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return result;
        }
        try {
            JsonNode array = mapper.readTree(json);
            if (!array.isArray()) {
                return result;
            }
            int budget = MAX_CONTEXT_CHARS;
            for (JsonNode item : array) {
                String fileName = item.path("fileName").asText("attachment");
                String text = item.path("rawText").asText("");
                String id = item.path("id").asText("");
                if (!id.isBlank()) {
                    text = store.text(id).orElse(text);
                }
                if (text.isBlank()) {
                    continue;
                }
                if (conversationId != null && !conversationId.isBlank()) {
                    String format = item.path("format").asText(formatOf(fileName));
                    store.save(conversationId, fileName, format, text.getBytes(StandardCharsets.UTF_8).length, text);
                }
                String value = clip(text, Math.max(1000, budget));
                budget -= value.length();
                result.add(new AttachmentContext(fileName, value));
                if (budget <= 1000) {
                    break;
                }
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid contextAttachments: " + e.getMessage(), e);
        }
        return result;
    }

    /** 完整前端 upload-batch 契约。 */
    public Map<String, Object> uploadBatchView(AttachmentInfo info, String text) {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("success", true);
        file.put("id", info.id());
        file.put("fileName", info.fileName());
        file.put("format", info.format());
        file.put("charCount", info.charCount());
        file.put("fileSize", info.size());
        file.put("rawText", clip(text, RAW_TEXT_RETURN_CHARS));
        file.put("rawTextPreview", info.preview());
        file.put("vfsPath", "attachment://" + info.id());
        file.put("parsedTextVfsPath", "attachment://" + info.id());
        file.put("filePath", "attachment://" + info.id());
        return file;
    }

    public Map<String, Object> view(AttachmentInfo info) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", info.id());
        value.put("fileName", info.fileName());
        value.put("format", info.format());
        value.put("size", info.size());
        value.put("charCount", info.charCount());
        value.put("preview", info.preview());
        value.put("createdAt", info.createdAt());
        return value;
    }

    public Optional<String> text(String id) {
        return store.text(id);
    }

    private String decodeText(byte[] bytes) {
        for (int i = 0; i < Math.min(bytes.length, 2048); i++) {
            if (bytes[i] == 0) {
                throw new IllegalArgumentException("binary file is not supported");
            }
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private String parsePdf(byte[] bytes) {
        try (PDDocument document = PDDocument.load(new ByteArrayInputStream(bytes))) {
            return new PDFTextStripper().getText(document);
        } catch (Exception e) {
            throw new IllegalArgumentException("pdf parse failed: " + e.getMessage(), e);
        }
    }

    private String formatOf(String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1);
        return switch (extension) {
            case "md", "markdown" -> "md";
            case "txt", "text", "log" -> "txt";
            case "pdf" -> "pdf";
            default -> extension;
        };
    }

    private String clip(String text, int maxChars) {
        return text.length() <= maxChars ? text : text.substring(0, maxChars) + "\n...[truncated]";
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
