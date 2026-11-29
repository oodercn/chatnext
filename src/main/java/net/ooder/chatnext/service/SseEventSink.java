package net.ooder.chatnext.service;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public class SseEventSink implements ChatEventSink {

    private final SseEmitter emitter;

    public SseEventSink(SseEmitter emitter) {
        this.emitter = emitter;
    }

    @Override
    public synchronized void event(String type, Object data) {
        try {
            emitter.send(SseEmitter.event().name(type).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            throw new ClientGoneException(e);
        }
    }

    @Override
    public void complete() {
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // Client already gone.
        }
    }

    public static class ClientGoneException extends RuntimeException {
        public ClientGoneException(Throwable cause) {
            super(cause);
        }
    }
}
