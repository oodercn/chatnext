package net.ooder.chatnext.store;

import jakarta.annotation.PostConstruct;
import net.ooder.chatnext.config.ChatNextProperties;
import net.ooder.chatnext.model.AttachmentInfo;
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
import java.util.Optional;
import java.util.UUID;

/** 附件正文与元信息持久化。 */
@Component
public class AttachmentStore {

    private final ChatNextProperties properties;

    public AttachmentStore(ChatNextProperties properties) {
        this.properties = properties;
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
                    CREATE TABLE IF NOT EXISTS attachment (
                        id TEXT PRIMARY KEY,
                        conversation_id TEXT,
                        file_name TEXT NOT NULL,
                        format TEXT NOT NULL,
                        size INTEGER NOT NULL,
                        char_count INTEGER NOT NULL,
                        content TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_attachment_conversation ON attachment(conversation_id, created_at)");
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + Path.of(properties.getDbPath()).toAbsolutePath());
    }

    /** 同一会话内同名文件覆盖，避免重复上传产生多条记录。 */
    public synchronized AttachmentInfo save(String conversationId, String fileName, String format,
                                            long size, String text) {
        String preview = text.length() <= 200 ? text : text.substring(0, 200);
        long now = System.currentTimeMillis();
        if (conversationId != null && !conversationId.isBlank()) {
            Optional<AttachmentInfo> existing = findByConversationAndName(conversationId, fileName);
            String id = existing.map(AttachmentInfo::id).orElseGet(() -> UUID.randomUUID().toString());
            if (existing.isPresent()) {
                try (Connection connection = connect();
                     PreparedStatement ps = connection.prepareStatement(
                             "UPDATE attachment SET format=?,size=?,char_count=?,content=?,created_at=? WHERE id=?")) {
                    ps.setString(1, format);
                    ps.setLong(2, size);
                    ps.setInt(3, text.length());
                    ps.setString(4, text);
                    ps.setLong(5, now);
                    ps.setString(6, id);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    throw new IllegalStateException("update attachment failed", e);
                }
                return new AttachmentInfo(id, conversationId, fileName, format, size, text.length(), preview, now);
            }
            return insert(id, conversationId, fileName, format, size, text, preview, now);
        }
        return insert(UUID.randomUUID().toString(), null, fileName, format, size, text, preview, now);
    }

    private AttachmentInfo insert(String id, String conversationId, String fileName, String format,
                                  long size, String text, String preview, long now) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "INSERT INTO attachment(id,conversation_id,file_name,format,size,char_count,content,created_at) VALUES(?,?,?,?,?,?,?,?)")) {
            ps.setString(1, id);
            ps.setString(2, conversationId);
            ps.setString(3, fileName);
            ps.setString(4, format);
            ps.setLong(5, size);
            ps.setInt(6, text.length());
            ps.setString(7, text);
            ps.setLong(8, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("insert attachment failed", e);
        }
        return new AttachmentInfo(id, conversationId, fileName, format, size, text.length(), preview, now);
    }

    private Optional<AttachmentInfo> findByConversationAndName(String conversationId, String fileName) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,conversation_id,file_name,format,size,char_count,content,created_at FROM attachment "
                             + "WHERE conversation_id=? AND file_name=?")) {
            ps.setString(1, conversationId);
            ps.setString(2, fileName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readInfo(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("find attachment failed", e);
        }
    }

    public synchronized List<AttachmentInfo> list(String conversationId) {
        List<AttachmentInfo> result = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,conversation_id,file_name,format,size,char_count,content,created_at FROM attachment "
                             + "WHERE conversation_id=? ORDER BY created_at")) {
            ps.setString(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(readInfo(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("list attachments failed", e);
        }
        return result;
    }

    public synchronized Optional<String> text(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("SELECT content FROM attachment WHERE id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString("content")) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("read attachment failed", e);
        }
    }

    public synchronized Optional<AttachmentInfo> info(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement(
                     "SELECT id,conversation_id,file_name,format,size,char_count,content,created_at FROM attachment WHERE id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readInfo(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("read attachment failed", e);
        }
    }

    public synchronized void delete(String id) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("DELETE FROM attachment WHERE id=?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("delete attachment failed", e);
        }
    }

    public synchronized void deleteByConversation(String conversationId) {
        try (Connection connection = connect();
             PreparedStatement ps = connection.prepareStatement("DELETE FROM attachment WHERE conversation_id=?")) {
            ps.setString(1, conversationId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("delete conversation attachments failed", e);
        }
    }

    private AttachmentInfo readInfo(ResultSet rs) throws SQLException {
        String content = rs.getString("content");
        String preview = content == null ? "" : (content.length() <= 200 ? content : content.substring(0, 200));
        return new AttachmentInfo(rs.getString("id"), rs.getString("conversation_id"),
                rs.getString("file_name"), rs.getString("format"), rs.getLong("size"),
                rs.getInt("char_count"), preview, rs.getLong("created_at"));
    }
}
