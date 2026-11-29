package net.ooder.chatnext.service;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class StreamRegistry {

    private final Map<String, AtomicBoolean> streams = new ConcurrentHashMap<>();

    public AtomicBoolean register(String conversationId) {
        return streams.computeIfAbsent(conversationId, ignored -> new AtomicBoolean(false));
    }

    public void cancel(String conversationId) {
        if (conversationId == null) {
            return;
        }
        AtomicBoolean flag = streams.get(conversationId);
        if (flag != null) {
            flag.set(true);
        }
    }

    public void unregister(String conversationId, AtomicBoolean flag) {
        if (conversationId != null && flag != null) {
            streams.remove(conversationId, flag);
        }
    }
}
