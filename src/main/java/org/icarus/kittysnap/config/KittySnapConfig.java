package org.icarus.kittysnap.config;

import de.exlll.configlib.Comment;
import de.exlll.configlib.Configuration;
import lombok.Getter;
import lombok.EqualsAndHashCode;

import java.util.ArrayList;
import java.util.List;

@Configuration
@Getter
public final class KittySnapConfig {

    public KittySnapConfig() {
    }

    // Napcat 连接 

    public Napcat napcat = new Napcat();

    @Configuration
    @Getter
    @EqualsAndHashCode
    public static final class Napcat {
        @Comment({"Napcat 反向 WebSocket 地址", "格式: ws://IP:端口", "Napcat WebUI 中设置的监听 IP 和端口"})
        public String wsUrl = "ws://127.0.0.1:6700";

        @Comment({"连接认证 Token", "留空表示不需要认证"})
        public String token = "";

        @Comment("连接超时时间（秒）")
        public int connectTimeout = 10;

        @Comment("自动重连延迟（秒），最小 1 秒")
        public int reconnectDelay = 5;

        @Comment("WebSocket 工作线程名称")
        public String threadName = "Napcat-WebSocket";

        @Comment("正常关闭时的 WebSocket 状态码")
        public int closeCode = 1000;

        @Comment("正常关闭时的提示原因")
        public String closeReason = "Plugin shutting down";

        @Comment("手动重连时的关闭原因")
        public String manualReconnectReason = "Manual reconnect";

        @Comment({"离线消息队列容量", "断线和补发期间共用的待发消息上限，满时丢弃最早的待发消息，0 表示不缓存"})
        public int maxOfflineMessages = 200;

        @Comment("离线消息最长保留时间（秒），超时后不再补发")
        public int offlineMessageTtlSeconds = 300;

        @Comment({"重连后补发离线消息的间隔（毫秒）", "第一条立即补发，之后每条等待该间隔；0 表示不额外限速"})
        public int replayIntervalMs = 100;

        @Comment("调试消息截断长度（超过此长度加 ... 省略）")
        public int debugTruncateLength = 200;
    }

    // 监听群聊 

    @Comment({"监听群号列表", "格式:", "  - 123456789", "  - 987654321"})
    public List<Long> groups = new ArrayList<>();

    // 聊天转发 

    public ChatForward chatForward = new ChatForward();

    @Configuration
    @Getter
    public static final class ChatForward {
        @Comment("游戏内聊天 → QQ群 转发总开关")
        public boolean enabled = true;

        @Comment({"消息格式。占位符:", "  %s = 玩家显示名称", "  %s = 消息内容"})
        public String format = "[MC] <%s> %s";

        @Comment({"转发目标群列表", "留空则转发到上方 groups 中的所有群"})
        public List<Long> targetGroups = new ArrayList<>();

        @Comment("转发回复消息时，回复消息的最大长度")
        public int maximumReplyingSummaryLength = 6;

        @Comment("转发转发消息时，转发消息的最大行数")
        public int maximumForwardingSummaryLines = 5;

        @Comment("是否解析图片；默认开启")
        public Boolean parseImage = true;

        @Comment({"消息批处理 — 将多条游戏聊天合并为一条发送", "减少 WebSocket 请求频率，降低风控风险"})
        public Batching batching = new Batching();

        @Comment({"游戏聊天转发前缀过滤", "仅当消息以此前缀开头时才转发（如 \"qq\"）", "留空表示不过滤，转发所有消息"})
        public String chatPrefix = "qq";

        @Configuration
        @Getter
        public static final class Batching {
            @Comment("是否启用批处理")
            public boolean enabled = true;

            @Comment("批处理最大消息数，达到此数量后立即发送")
            public int maxBatchSize = 15;

            @Comment("批处理最大等待时间（秒），超时后自动发送")
            public int maxBatchInterval = 5;
        }
    }

    // 数据库 

    public Database database = new Database();

    @Configuration
    @Getter
    @EqualsAndHashCode
    public static final class Database {
        @Comment({"JDBC 连接 URL", "H2 示例：jdbc:h2:file:./plugins/KittySnap/data/messages;..."})
        public String jdbcUrl = "jdbc:h2:file:./plugins/KittySnap/data/messages;DB_CLOSE_DELAY=-1;MODE=MySQL";

        @Comment("JDBC 驱动类")
        public String driverClass = "org.h2.Driver";

        @Comment("数据库用户名")
        public String username = "sa";

        @Comment("数据库密码")
        public String password = "";

        @Comment("数据表名")
        public String tableName = "group_messages";

        public Pool pool = new Pool();

        @Configuration
        @Getter
        @EqualsAndHashCode
        public static final class Pool {
            @Comment("连接池名称（日志标识）")
            public String poolName = "KittySnap-Hikari";

            @Comment("最大连接数")
            public int maxSize = 10;

            @Comment("最小空闲连接")
            public int minIdle = 2;

            @Comment("连接超时（毫秒）")
            public int connectionTimeout = 5000;

            @Comment("空闲超时（毫秒）")
            public int idleTimeout = 300000;

            @Comment("最大存活时间（毫秒）")
            public int maxLifetime = 600000;

            @Comment("是否启用预处理语句缓存")
            public boolean cachePrepStmts = true;

            @Comment("预处理语句缓存大小")
            public int prepStmtCacheSize = 250;

            @Comment("预处理语句 SQL 长度限制")
            public int prepStmtCacheSqlLimit = 2048;
        }
    }

    // 杂项 

    public Misc misc = new Misc();

    @Configuration
    @Getter
    public static final class Misc {
        @Comment("在控制台记录转发到游戏的 QQ 群消息，不影响游戏内显示或调试模式")
        public boolean logQqMessages = true;

        @Comment("数据库昵称截断长度")
        public int nicknameTruncateLength = 128;
    }

    void validate() {
        napcat.connectTimeout = Math.max(5, napcat.connectTimeout);
        napcat.reconnectDelay = Math.max(1, napcat.reconnectDelay);
        napcat.maxOfflineMessages = Math.clamp(napcat.maxOfflineMessages, 0, 10_000);
        napcat.offlineMessageTtlSeconds = Math.clamp(napcat.offlineMessageTtlSeconds, 1, 86_400);
        napcat.replayIntervalMs = Math.clamp(napcat.replayIntervalMs, 0, 60_000);
        napcat.debugTruncateLength = Math.max(50, napcat.debugTruncateLength);
        chatForward.maximumReplyingSummaryLength = Math.max(0, chatForward.maximumReplyingSummaryLength);
        chatForward.maximumForwardingSummaryLines = Math.max(0, chatForward.maximumForwardingSummaryLines);
        misc.nicknameTruncateLength = Math.clamp(misc.nicknameTruncateLength, 32, 128);

        var pool = database.pool;
        pool.maxSize = Math.max(1, pool.maxSize);
        pool.minIdle = Math.clamp(pool.minIdle, 0, pool.maxSize);
        pool.connectionTimeout = Math.max(1000, pool.connectionTimeout);
        pool.idleTimeout = Math.max(60000, pool.idleTimeout);
        pool.maxLifetime = Math.max(180000, pool.maxLifetime);
        pool.prepStmtCacheSize = Math.max(25, pool.prepStmtCacheSize);
        pool.prepStmtCacheSqlLimit = Math.max(512, pool.prepStmtCacheSqlLimit);
    }
}
