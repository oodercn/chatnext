package net.ooder.chatnext.service.tool;

import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.Map;

@Component
public class TimeTool implements Tool {

    @Override
    public String name() {
        return "time.now";
    }

    @Override
    public String description() {
        return "Return the current server time in ISO-8601 format and epoch milliseconds.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of("type", "object", "properties", Map.of(), "additionalProperties", false);
    }

    @Override
    public String execute(Map<String, Object> arguments) {
        return String.format(
                "{\"iso\":\"%s\",\"epochMillis\":%d,\"zone\":\"%s\"}",
                OffsetDateTime.now(),
                System.currentTimeMillis(),
                java.time.ZoneId.systemDefault().getId());
    }
}
