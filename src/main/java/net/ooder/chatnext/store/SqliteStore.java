package net.ooder.chatnext.store;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.model.Conversation;
import net.ooder.chatnext.model.Message;
import net.ooder.chatnext.model.StoredEvent;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class SqliteStore {

    private final ChatNextProperties properties;
    private final ObjectMapper mapper;

    public SqliteStore(ChatNextProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    @PostConstruct
    public void init() throws Exception {
        Path db = Path.of(properties.getDbPath()).toAbsolutePath();
        if (db.getParent() != null) {
            Files.createDirectories(db.getParent());
        }
        Class.forName("org.sqlite.JDBC");
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS conversation (
                        id TEXT PRIMARY KEY,
                        title TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS message (
                        id TEXT PRIMARY KEY,
                        conversation_id TEXT NOT NULL,
                        role TEXT NOT NULL,
                        content TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS event (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        conversation_id TEXT NOT NULL,
                        type TEXT NOT NULL,
                        data TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_message_conversation ON message(conversation_id, created_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_event_conversation ON event(conversation_id, created_at)");
            ensureConversationDeletedColumn(connection);
        }
    }

    private void ensureConversationDeletedColumn(Connection connection) throws SQLException {
        boolean hasColumn = false;
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA table_info(conversation)")) {
            while (rs.next()) {
                if ("deleted_at".equalsIgnoreCase(rs.getString("name"))) {
                    hasColumn = true;
                    break;
                }
            }
        }
        if (!hasColumn) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE conversation ADD COLUMN deleted_at INTEGER");
            }
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + Path.of(properties.getDbPath()).toAbsolutePath());
    }

    public synchronized Conversation createConversation(String title) {
        long now = System.currentTimeMillis();
        String id = UUID.randomUUID().toString();
        String normalized = (title == null || title.isBlank()) ? "New conversation" : title.trim();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO conversation(id, title, created_at, updated_at) VALUES(?,?,?,?)")) {
            ps.setString(1, id);
            ps.setString(2, normalized);
            ps.setLong(3, now);
            ps.setLong(4, now);
            ps.executeUpdate();
            return new Conversation(id, normalized, now, now);
        } catch (SQLException e) {
            throw new IllegalStateException("create conversation failed", e);
        }
    }

    public synchronized List<Conversation> listConversations() {
        List<Conversation> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id, title, created_at, updated_at FROM conversation "
                             + "WHERE deleted_at IS NULL ORDER BY updated_at DESC LIMIT 100");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new Conversation(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4)));
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException("list conversations failed", e);
        }
    }

    public synchronized List<Conversation> listDeletedConversations() {
        List<Conversation> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id, title, created_at, updated_at FROM conversation "
                             + "WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC LIMIT 100");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new Conversation(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4)));
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException("list deleted conversations failed", e);
        }
    }

    public synchronized List<Conversation> searchConversations(String query) {
        List<Conversation> result = new ArrayList<>();
        if (query == null || query.isBlank()) {
            return listConversations();
        }
        String pattern = "%" + query.trim() + "%";
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT c.id, c.title, c.created_at, c.updated_at FROM conversation c "
                             + "WHERE c.deleted_at IS NULL AND (c.title LIKE ? OR EXISTS ("
                             + "SELECT 1 FROM message m WHERE m.conversation_id=c.id AND m.content LIKE ?)) "
                             + "ORDER BY c.updated_at DESC LIMIT 50")) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new Conversation(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("search conversations failed", e);
        }
        return result;
    }

    public synchronized Conversation getConversation(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id, title, created_at, updated_at FROM conversation WHERE id=? AND deleted_at IS NULL")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Conversation(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getLong(4));
                }
                return null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("get conversation failed", e);
        }
    }

    public synchronized boolean renameConversation(String id, String title) {
        String normalized = title == null ? "" : title.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("title is required");
        }
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE conversation SET title=?, updated_at=? WHERE id=? AND deleted_at IS NULL")) {
            ps.setString(1, normalized.length() > 100 ? normalized.substring(0, 100) : normalized);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("rename conversation failed", e);
        }
    }

    public synchronized boolean softDeleteConversation(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE conversation SET deleted_at=? WHERE id=? AND deleted_at IS NULL")) {
            ps.setLong(1, System.currentTimeMillis());
            ps.setString(2, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("delete conversation failed", e);
        }
    }

    public synchronized boolean restoreConversation(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE conversation SET deleted_at=NULL WHERE id=? AND deleted_at IS NOT NULL")) {
            ps.setString(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("restore conversation failed", e);
        }
    }

    public synchronized void touchConversation(String id, String title) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "UPDATE conversation SET title=?, updated_at=? WHERE id=?")) {
            ps.setString(1, title);
            ps.setLong(2, System.currentTimeMillis());
            ps.setString(3, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("touch conversation failed", e);
        }
    }

    public synchronized Message addMessage(String conversationId, String role, String content) {
        long now = System.currentTimeMillis();
        Message message = new Message(UUID.randomUUID().toString(), conversationId, role, content == null ? "" : content, now);
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO message(id, conversation_id, role, content, created_at) VALUES(?,?,?,?,?)")) {
            ps.setString(1, message.id());
            ps.setString(2, message.conversationId());
            ps.setString(3, message.role());
            ps.setString(4, message.content());
            ps.setLong(5, message.createdAt());
            ps.executeUpdate();
            return message;
        } catch (SQLException e) {
            throw new IllegalStateException("add message failed", e);
        }
    }

    public synchronized List<Message> listMessages(String conversationId, int limit) {
        List<Message> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id, conversation_id, role, content, created_at FROM message " +
                             "WHERE conversation_id=? ORDER BY created_at DESC LIMIT ?")) {
            ps.setString(1, conversationId);
            ps.setInt(2, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new Message(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list messages failed", e);
        }
        java.util.Collections.reverse(result);
        return result;
    }

    public synchronized void addEvent(String conversationId, String type, Object data) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO event(conversation_id, type, data, created_at) VALUES(?,?,?,?)")) {
            ps.setString(1, conversationId);
            ps.setString(2, type);
            ps.setString(3, mapper.writeValueAsString(data));
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (Exception e) {
            // Event persistence is best-effort and must never break the live stream.
            org.slf4j.LoggerFactory.getLogger(SqliteStore.class).warn("persist event failed: {}", e.getMessage());
        }
    }

    public synchronized List<StoredEvent> listEvents(String conversationId, int limit) {
        List<StoredEvent> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT type, data, created_at FROM event WHERE conversation_id=? ORDER BY created_at ASC LIMIT ?")) {
            ps.setString(1, conversationId);
            ps.setInt(2, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> data;
                    try {
                        data = mapper.readValue(rs.getString(2), new TypeReference<Map<String, Object>>() {
                        });
                    } catch (Exception parseError) {
                        data = java.util.Map.of();
                    }
                    result.add(new StoredEvent(rs.getString(1), data, rs.getLong(3)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list events failed", e);
        }
        return result;
    }

    public synchronized List<StoredEvent> listEvents(String conversationId, int offset, int limit) {
        List<StoredEvent> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT type, data, created_at FROM event WHERE conversation_id=? "
                             + "ORDER BY created_at ASC LIMIT ? OFFSET ?")) {
            ps.setString(1, conversationId);
            ps.setInt(2, Math.max(1, limit));
            ps.setInt(3, Math.max(0, offset));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> data;
                    try {
                        data = mapper.readValue(rs.getString(2), new TypeReference<Map<String, Object>>() {
                        });
                    } catch (Exception parseError) {
                        data = java.util.Map.of();
                    }
                    result.add(new StoredEvent(rs.getString(1), data, rs.getLong(3)));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list events failed", e);
        }
        return result;
    }

    public synchronized int countEvents(String conversationId) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT COUNT(*) FROM event WHERE conversation_id=?")) {
            ps.setString(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("count events failed", e);
        }
    }

    public synchronized void deleteConversation(String id) {
        try (Connection connection = connect()) {
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM message WHERE conversation_id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM event WHERE conversation_id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM conversation WHERE id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("delete conversation failed", e);
        }
    }

    @PreDestroy
    public void close() {
        // Connections are short-lived; nothing to close.
    }
}
