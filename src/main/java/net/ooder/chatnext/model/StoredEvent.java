package net.ooder.chatnext.model;

import java.util.Map;

public record StoredEvent(String type, Map<String, Object> data, long createdAt) {
}
