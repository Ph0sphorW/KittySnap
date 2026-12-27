package org.icarus.kittysnap.database;

import org.icarus.kittysnap.config.ConfigurationManager;
import org.jetbrains.annotations.Nullable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.function.BiConsumer;

import static org.icarus.kittysnap.message.Placeholders.of;

public class MessageRepository {

    private final ConfigurationManager cfg;
    private final ConnectionPoolManager pool;
    private final String tableName;

    private BiConsumer<String, Map<String, Object>> debugConsumer;

    MessageRepository(ConfigurationManager cfg, ConnectionPoolManager pool) {
        this.cfg = cfg;
        this.pool = pool;
        this.tableName = cfg.getConfig().getDatabase().getTableName();
    }

    void setDebugConsumer(BiConsumer<String, Map<String, Object>> c) {
        this.debugConsumer = c;
    }

    private void debug(String key, Map<String, Object> placeholders) {
        if (debugConsumer != null) debugConsumer.accept(key, placeholders);
    }

    /**
     * 建表
     */
    boolean createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS %s (
                    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                    group_id    BIGINT       NOT NULL,
                    user_id     BIGINT       NOT NULL,
                    nickname    VARCHAR(128),
                    raw_message TEXT         NOT NULL,
                    message_id  BIGINT,
                    message_seq VARCHAR(64),
                    msg_time    BIGINT,
                    created_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
                )""".formatted(tableName);

        String idx = "CREATE INDEX IF NOT EXISTS idx_%s_group_id ON %s (group_id)".formatted(tableName, tableName);

        try (Connection conn = pool.getConnection(); Statement st = conn.createStatement()) {
            st.execute(sql);
            st.execute(idx);
            cfg.log().fine("database.table-created", of("table", tableName));
            return true;
        } catch (SQLException e) {
            cfg.log().severe("database.table-create-failed", e);
            return false;
        }
    }

    /**
     * 插入消息，返回 ID 或 -1
     */
    boolean insert(long groupId, long userId, String nickname, String rawMessage,
                   long messageId, String messageSeq, long msgTime) {
        if (!pool.isReady()) return false;

        String sql = "INSERT INTO %s (group_id, user_id, nickname, raw_message, message_id, message_seq, msg_time) "
                .formatted(tableName) + "VALUES (?, ?, ?, ?, ?, ?, ?)";

        long start = System.currentTimeMillis();

        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            int trunc = cfg.getConfig().getMisc().getNicknameTruncateLength();
            ps.setLong(1, groupId);
            ps.setLong(2, userId);
            ps.setString(3, nickname != null && nickname.length() > trunc ? nickname.substring(0, trunc) : nickname);
            ps.setString(4, rawMessage);
            ps.setLong(5, messageId);
            ps.setString(6, messageSeq);
            ps.setLong(7, msgTime);
            ps.executeUpdate();

            long elapsed = System.currentTimeMillis() - start;
            long id = -1;
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) id = rs.getLong(1);
            }

            cfg.log().fine("database.insert-message", of("group_id", groupId, "user_id", userId, "row", id));
            debug("debug.db-insert", of("group_id", groupId, "user_id", userId, "content", rawMessage,
                    "row", id, "time", elapsed));

            var stats = pool.getPoolStats();
            debug("debug.db-pool", of("active", stats.active(), "idle", stats.idle(), "waiting", stats.waiting()));

            return true;

        } catch (SQLException e) {
            cfg.log().warning("database.insert-error", e, of("message", e.getMessage()));
            return false;
        }
    }

    /**
     * 按 message_id 查询已存储的原始消息
     *
     * @param groupId   群号
     * @param messageId OneBot 消息 ID
     * @return 查询结果，包含 nickname 和已加工的 message；未找到返回 null
     *
     */
    public @Nullable OriginalMessage queryByMessageId(long groupId, long messageId) {
        if (!pool.isReady()) return null;
        String sql = "SELECT nickname, raw_message FROM %s WHERE group_id = ? AND message_id = ? LIMIT 1"
                .formatted(tableName);
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setLong(2, messageId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String nick = rs.getString("nickname");
                    String raw = rs.getString("raw_message");
                    if (nick == null) nick = cfg.formatter().getMessages().getInternal().getUnknownSender();
                    if (raw == null) raw = "";
                    return new OriginalMessage(nick, raw);
                }
            }
        } catch (SQLException e) {
            cfg.log().warning("database.query-failed", e, of("message_id", messageId));
        }
        return null;
    }

}
