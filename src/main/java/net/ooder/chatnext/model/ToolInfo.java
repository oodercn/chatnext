package net.ooder.chatnext.model;

import java.util.Map;

public record ToolInfo(String name, String description, Map<String, Object> parameters) {
}
