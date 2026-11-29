package net.ooder.chatnext.api;

import net.ooder.chatnext.model.AttachmentInfo;
import net.ooder.chatnext.service.AttachmentService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 附件上传、列表与删除；同时兼容完整前端的 upload-batch 契约。 */
@RestController
public class AttachmentController {

    private final AttachmentService service;

    public AttachmentController(AttachmentService service) {
        this.service = service;
    }

    @PostMapping(value = "/api/chat/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file,
                                      @RequestParam(required = false) String conversationId) throws Exception {
        AttachmentInfo info = service.upload(conversationId, file.getOriginalFilename(), file.getBytes());
        Map<String, Object> value = new LinkedHashMap<>(service.view(info));
        value.put("rawText", service.text(info.id()).orElse(""));
        return value;
    }

    @GetMapping("/api/chat/attachments")
    public Map<String, Object> list(@RequestParam(required = false) String conversationId) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (AttachmentInfo info : service.list(conversationId)) {
            items.add(service.view(info));
        }
        return Map.of("attachments", items);
    }

    @DeleteMapping("/api/chat/attachments/{id}")
    public Map<String, Object> delete(@PathVariable String id) {
        service.delete(id);
        return Map.of("ok", true);
    }

    /** 完整前端 AttachmentBar 的上传契约。 */
    @PostMapping(value = "/api/attachment/upload-batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadBatch(@RequestParam("files") MultipartFile[] files,
                                           @RequestParam(required = false) String conversationId) {
        List<Map<String, Object>> results = new ArrayList<>();
        int successCount = 0;
        int totalChars = 0;
        for (MultipartFile file : files) {
            String fileName = file.getOriginalFilename();
            try {
                AttachmentInfo info = service.upload(conversationId, fileName, file.getBytes());
                String text = service.text(info.id()).orElse("");
                results.add(service.uploadBatchView(info, text));
                successCount++;
                totalChars += info.charCount();
            } catch (Exception e) {
                Map<String, Object> failure = new LinkedHashMap<>();
                failure.put("success", false);
                failure.put("fileName", fileName);
                failure.put("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                results.add(failure);
            }
        }
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("success", successCount > 0);
        value.put("successCount", successCount);
        value.put("fileCount", files.length);
        value.put("totalCharCount", totalChars);
        value.put("files", results);
        return value;
    }
}
