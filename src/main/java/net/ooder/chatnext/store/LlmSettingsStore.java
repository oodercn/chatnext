package net.ooder.chatnext.store;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.model.LlmSettings;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class LlmSettingsStore {

    private final ChatNextProperties properties;
    private final ObjectMapper mapper;
    private LlmSettings current;

    public LlmSettingsStore(ChatNextProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    @PostConstruct
    public synchronized void init() throws Exception {
        Path path = Path.of(properties.getSettingsPath()).toAbsolutePath();
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        if (Files.exists(path)) {
            try {
                current = mapper.readValue(path.toFile(), LlmSettings.class);
                return;
            } catch (Exception ignored) {
                // Keep defaults if the file is unreadable; it will be rewritten on next save.
            }
        }
        LlmSettings defaults = LlmSettings.defaults();
        current = new LlmSettings(
                env("CHATNEXT_LLM_PROVIDER", defaults.provider()),
                env("CHATNEXT_LLM_BASE_URL", defaults.baseUrl()),
                env("CHATNEXT_LLM_API_KEY", defaults.apiKey()),
                env("CHATNEXT_LLM_MODEL", defaults.model()),
                defaults.temperature());
        save(current);
    }

    private String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    public synchronized LlmSettings get() {
        return current;
    }

    public synchronized LlmSettings save(LlmSettings settings) {
        this.current = settings;
        try {
            Path path = Path.of(properties.getSettingsPath()).toAbsolutePath();
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            mapper.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), settings);
        } catch (Exception e) {
            throw new IllegalStateException("save llm settings failed", e);
        }
        return current;
    }
}
