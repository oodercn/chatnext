package net.ooder.chatnext.model;

public record Message(String id, String conversationId, String role, String content, long createdAt) {
}
