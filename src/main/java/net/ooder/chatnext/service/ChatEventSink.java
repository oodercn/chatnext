package net.ooder.chatnext.service;

public interface ChatEventSink {

    void event(String type, Object data);

    void complete();
}
