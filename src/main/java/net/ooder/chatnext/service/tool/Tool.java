package net.ooder.chatnext.service.tool;

import java.util.Map;

public interface Tool {

    String name();

    String description();

    Map<String, Object> parameters();

    String execute(Map<String, Object> arguments) throws Exception;
}
