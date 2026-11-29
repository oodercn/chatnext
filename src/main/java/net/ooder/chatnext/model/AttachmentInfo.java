package net.ooder.chatnext.model;

/** 附件元信息（不含正文）。 */
public record AttachmentInfo(
        String id,
        String conversationId,
        String fileName,
        String format,
        long size,
        int charCount,
        String preview,
        long createdAt) {
}
