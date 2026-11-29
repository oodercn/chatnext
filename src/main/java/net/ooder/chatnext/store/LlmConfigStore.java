package net.ooder.chatnext.store;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.model.LlmModel;
import net.ooder.chatnext.model.LlmProvider;
import net.ooder.chatnext.model.LlmSettings;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 多模型配置持久化（SQLite）。
 *
 * <p>与 {@link SqliteStore} 共用同一个数据库文件；首次启动时把旧的
 * {@code llm-settings.json} 迁移为一条默认 Provider + Model。</p>
 */
@Component
public class LlmConfigStore {

    private final ChatNextProperties properties;
    private final LlmSettingsStore settingsStore;

    public LlmConfigStore(ChatNextProperties properties, LlmSettingsStore settingsStore) {
        this.properties = properties;
        this.settingsStore = settingsStore;
    }

    @PostConstruct
    public synchronized void init() throws Exception {
        Path db = Path.of(properties.getDbPath()).toAbsolutePath();
        if (db.getParent() != null) {
            Files.createDirectories(db.getParent());
        }
        Class.forName("org.sqlite.JDBC");
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS llm_provider (
                        id TEXT PRIMARY KEY,
                        name TEXT NOT NULL,
                        type TEXT NOT NULL,
                        base_url TEXT NOT NULL,
                        api_key TEXT NOT NULL DEFAULT '',
                        enabled INTEGER NOT NULL DEFAULT 1,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS llm_model (
                        id TEXT PRIMARY KEY,
                        provider_id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        display_name TEXT NOT NULL,
                        temperature REAL NOT NULL DEFAULT 0.2,
                        max_tokens INTEGER NOT NULL DEFAULT 0,
                        enabled INTEGER NOT NULL DEFAULT 1,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_llm_model_provider ON llm_model(provider_id)");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS llm_agent_binding (
                        agent_id TEXT PRIMARY KEY,
                        model_id TEXT NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """);
            ensureConversationModelColumn(connection);
        }
        seedDefaults();
    }

    private void ensureConversationModelColumn(Connection connection) throws SQLException {
        boolean hasColumn = false;
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA table_info(conversation)")) {
            while (rs.next()) {
                if ("model_id".equalsIgnoreCase(rs.getString("name"))) {
                    hasColumn = true;
                    break;
                }
            }
        }
        if (!hasColumn) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE conversation ADD COLUMN model_id TEXT");
            }
        }
    }

    private void seedDefaults() {
        if (!providers().isEmpty()) {
            return;
        }
        LlmSettings legacy = settingsStore.get();
        long now = System.currentTimeMillis();
        LlmProvider provider = new LlmProvider("default", "默认供应商", legacy.provider(),
                legacy.baseUrl(), legacy.apiKey(), true, now, now);
        createProvider(provider);
        createModel(new LlmModel("default", "default", legacy.model(), legacy.model(),
                legacy.temperature(), 0, true, now, now));
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + Path.of(properties.getDbPath()).toAbsolutePath());
    }

    /* ==================== provider ==================== */

    public synchronized List<LlmProvider> providers() {
        List<LlmProvider> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,name,type,base_url,api_key,enabled,created_at,updated_at FROM llm_provider ORDER BY created_at")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(readProvider(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list llm providers failed", e);
        }
        return result;
    }

    public synchronized Optional<LlmProvider> provider(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,name,type,base_url,api_key,enabled,created_at,updated_at FROM llm_provider WHERE id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readProvider(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("get llm provider failed", e);
        }
    }

    public synchronized LlmProvider createProvider(LlmProvider provider) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO llm_provider(id,name,type,base_url,api_key,enabled,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?)")) {
            ps.setString(1, provider.id());
            ps.setString(2, provider.name());
            ps.setString(3, provider.type());
            ps.setString(4, provider.baseUrl());
            ps.setString(5, provider.apiKey());
            ps.setInt(6, provider.enabled() ? 1 : 0);
            ps.setLong(7, provider.createdAt());
            ps.setLong(8, provider.updatedAt());
            ps.executeUpdate();
            return provider;
        } catch (SQLException e) {
            throw new IllegalStateException("create llm provider failed", e);
        }
    }

    public synchronized void updateProvider(LlmProvider provider) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE llm_provider SET name=?,type=?,base_url=?,api_key=?,enabled=?,updated_at=? WHERE id=?")) {
            ps.setString(1, provider.name());
            ps.setString(2, provider.type());
            ps.setString(3, provider.baseUrl());
            ps.setString(4, provider.apiKey());
            ps.setInt(5, provider.enabled() ? 1 : 0);
            ps.setLong(6, provider.updatedAt());
            ps.setString(7, provider.id());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("update llm provider failed", e);
        }
    }

    public synchronized void deleteProvider(String id) {
        try (Connection connection = connect()) {
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM llm_model WHERE provider_id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM llm_provider WHERE id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("delete llm provider failed", e);
        }
    }

    /* ==================== model ==================== */

    public synchronized List<LlmModel> models() {
        List<LlmModel> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,provider_id,name,display_name,temperature,max_tokens,enabled,created_at,updated_at FROM llm_model ORDER BY created_at")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(readModel(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list llm models failed", e);
        }
        return result;
    }

    public synchronized Optional<LlmModel> model(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,provider_id,name,display_name,temperature,max_tokens,enabled,created_at,updated_at FROM llm_model WHERE id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readModel(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("get llm model failed", e);
        }
    }

    public synchronized LlmModel createModel(LlmModel model) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO llm_model(id,provider_id,name,display_name,temperature,max_tokens,enabled,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?)")) {
            ps.setString(1, model.id());
            ps.setString(2, model.providerId());
            ps.setString(3, model.name());
            ps.setString(4, model.displayName());
            ps.setDouble(5, model.temperature());
            ps.setInt(6, model.maxTokens());
            ps.setInt(7, model.enabled() ? 1 : 0);
            ps.setLong(8, model.createdAt());
            ps.setLong(9, model.updatedAt());
            ps.executeUpdate();
            return model;
        } catch (SQLException e) {
            throw new IllegalStateException("create llm model failed", e);
        }
    }

    public synchronized void updateModel(LlmModel model) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE llm_model SET provider_id=?,name=?,display_name=?,temperature=?,max_tokens=?,enabled=?,updated_at=? WHERE id=?")) {
            ps.setString(1, model.providerId());
            ps.setString(2, model.name());
            ps.setString(3, model.displayName());
            ps.setDouble(4, model.temperature());
            ps.setInt(5, model.maxTokens());
            ps.setInt(6, model.enabled() ? 1 : 0);
            ps.setLong(7, model.updatedAt());
            ps.setString(8, model.id());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("update llm model failed", e);
        }
    }

    public synchronized void deleteModel(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("DELETE FROM llm_model WHERE id=?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("delete llm model failed", e);
        }
    }

    /* ==================== agent binding ==================== */

    public synchronized String agentModel(String agentId) {
        if (agentId == null || agentId.isBlank()) {
            return null;
        }
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("SELECT model_id FROM llm_agent_binding WHERE agent_id=?")) {
            ps.setString(1, agentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("model_id") : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("get agent model failed", e);
        }
    }

    public synchronized void setAgentModel(String agentId, String modelId) {
        if (modelId == null || modelId.isBlank()) {
            try (Connection connection = connect();
                 PreparedStatement ps = connection.prepareStatement("DELETE FROM llm_agent_binding WHERE agent_id=?")) {
                ps.setString(1, agentId);
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("clear agent model failed", e);
            }
            return;
        }
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO llm_agent_binding(agent_id,model_id,updated_at) VALUES(?,?,?) "
                             + "ON CONFLICT(agent_id) DO UPDATE SET model_id=excluded.model_id, updated_at=excluded.updated_at")) {
            ps.setString(1, agentId);
            ps.setString(2, modelId);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("set agent model failed", e);
        }
    }

    public synchronized List<Map<String, Object>> agentBindings() {
        List<Map<String, Object>> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT agent_id,model_id,updated_at FROM llm_agent_binding ORDER BY agent_id")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("agentId", rs.getString("agent_id"));
                    item.put("modelId", rs.getString("model_id"));
                    item.put("updatedAt", rs.getLong("updated_at"));
                    result.add(item);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list agent bindings failed", e);
        }
        return result;
    }

    /* ==================== conversation binding ==================== */

    public synchronized String conversationModel(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return null;
        }
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("SELECT model_id FROM conversation WHERE id=?")) {
            ps.setString(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("model_id") : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("get conversation model failed", e);
        }
    }

    public synchronized boolean setConversationModel(String conversationId, String modelId) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("UPDATE conversation SET model_id=? WHERE id=?")) {
            ps.setString(1, modelId == null || modelId.isBlank() ? null : modelId);
            ps.setString(2, conversationId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("set conversation model failed", e);
        }
    }

    private LlmProvider readProvider(ResultSet rs) throws SQLException {
        return new LlmProvider(rs.getString("id"), rs.getString("name"), rs.getString("type"),
                rs.getString("base_url"), rs.getString("api_key"), rs.getInt("enabled") == 1,
                rs.getLong("created_at"), rs.getLong("updated_at"));
    }

    private LlmModel readModel(ResultSet rs) throws SQLException {
        return new LlmModel(rs.getString("id"), rs.getString("provider_id"), rs.getString("name"),
                rs.getString("display_name"), rs.getDouble("temperature"), rs.getInt("max_tokens"),
                rs.getInt("enabled") == 1, rs.getLong("created_at"), rs.getLong("updated_at"));
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }
}
