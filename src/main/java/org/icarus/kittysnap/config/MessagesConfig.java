package org.icarus.kittysnap.config;

import de.exlll.configlib.Configuration;
import de.exlll.configlib.NameFormatters;
import lombok.Getter;

import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

@Configuration
@Getter
public final class MessagesConfig {
    private static final Map<String, String> DEFAULTS = new MessagesConfig().templates();

    public static String defaultTemplate(String key) {
        return DEFAULTS.get(key);
    }

    /** 与 ConfigLib 采用相同的字段命名规则，供迁移和渲染共用。 */
    public Map<String, String> templates() {
        var result = new HashMap<String, String>();
        collectTemplates(result, "", this);
        return result;
    }

    private static void collectTemplates(Map<String, String> result, String prefix, Object section) {
        for (var field : section.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            String key = prefix + NameFormatters.LOWER_KEBAB_CASE.format(field.getName());
            try {
                Object value = field.get(section);
                if (value instanceof String text) {
                    result.put(key, text);
                } else if (value != null && field.getType().isAnnotationPresent(Configuration.class)) {
                    collectTemplates(result, key + ".", value);
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("无法读取语言配置 " + key, e);
            }
        }
    }

    // 通用

    public String prefix = "<gradient:#D7FFFF:#33CCFF>[KittySnap]</gradient>";

    // 颜色（集中配置区）

    public Colors colors = new Colors();

    @Configuration
    @Getter
    public static final class Colors {
        /**
         * 日志
         */
        public String log = "#99FF99";
        /**
         * 中性说明/次要信息
         */
        public String info = "#999999";
        /**
         * 警告
         */
        public String warning = "#FFFF99";
        /**
         * 错误
         */
        public String error = "#FF9999";
        /**
         * 调试
         */
        public String debug = "gray";
        /**
         * 高亮
         */
        public String highlight = "#CCFFFF";
        /**
         * 标志色
         */
        public String accent = "#D7FFFF";
        /**
         * 纯白
         */
        public String white = "white";
        /**
         * 金色
         */
        public String gold = "gold";
        /**
         * 发送者昵称
         */
        public String qqName = "#FFFF99";
    }

    // 插件生命周期

    public PluginMessages plugin = new PluginMessages();

    @Configuration
    @Getter
    public static final class PluginMessages {
        public String configReloaded = "<log>配置文件与语言文件已重载。</log>";
    }

    // WebSocket 连接

    public WebsocketMessages websocket = new WebsocketMessages();

    @Configuration
    @Getter
    public static final class WebsocketMessages {
        public String connecting = "<info>正在连接到 Napcat WebSocket: %url%</info>";
        public String connected = "<log>Napcat WebSocket 已连接: %url%</log>";
        public String connectFailed = "<error>Napcat WebSocket 连接失败: %message%</error>";
        public String connectError = "<error>创建 WebSocket 连接时出错。</error>";
        public String disconnected = "<warning>Napcat WebSocket 已断开。</warning>";
        public String reconnecting = "<info>将在 %delay% 秒后尝试重连...</info>";
        public String notConnected = "<error>WebSocket 未连接，无法发送消息。</error>";
        public String opened = "<log>WebSocket 连接已打开.</log>";
        public String closed = "<warning>WebSocket 连接已关闭: %code% %reason%</warning>";
        public String error = "<error>WebSocket 错误: %message%</error>";
        public String authEnabled = "<info>WebSocket 连接需要使用 Token 认证。</info>";
        public String heartbeatTimeout = "<warning>心跳超时: 已过 %elapsed% 秒（阈值 %threshold% 秒），触发重连。</warning>";
        public String sendFailed = "<error>发送消息到群 %group_id% 失败: %message%</error>";
    }

    // 群监听

    public GroupMessages group = new GroupMessages();

    @Configuration
    @Getter
    public static final class GroupMessages {
        public String listenerAdded = "<log>已添加群 %group_id% 的消息监听。</log>";
        public String listenerRemoved = "<log>已移除群 %group_id% 的消息监听。</log>";
        public String listenerError = "<error>群消息监听器执行出错: [群=%group_id% | 用户=%user%]</error>";
        public String unhandledMsg = "<info>收到未监听的群消息: %group_id%</info>";
    }

    // 游戏→QQ 转发

    public ChatForwardMessages chatForward = new ChatForwardMessages();

    @Configuration
    @Getter
    public static final class ChatForwardMessages {
        public String enabled = "<log>游戏聊天 → QQ群 转发已启用。</log>";
        public String disabled = "<warning>游戏聊天 → QQ群 转发已禁用。</warning>";
        public String forwarded = "<info>[聊天→QQ] %player%: %message%</info>";
    }

    // 调试日志

    public DebugMessages debug = new DebugMessages();

    @Configuration
    @Getter
    public static final class DebugMessages {
        public String enabled = "<log>调试模式已启用。</log>";
        public String disabled = "<warning>调试模式已关闭。</warning>";
        public String heartbeat = "<debug>[调试] 心跳包: time=%time%</debug>";
        public String wsOpen = "<debug>[调试] WebSocket 连接已打开</debug>";
        public String wsClose = "<debug>[调试] WebSocket 已关闭: %code% %reason%</debug>";
        public String wsError = "<debug>[调试] WebSocket 错误: %message%</debug>";
        public String msgReceived = "<debug>[调试] 收到原始消息: %json%</debug>";
        public String msgIgnored = "<debug>[调试] 忽略非群消息: type=%type%</debug>";
        public String msgDispatched = "<debug>[调试] 分发给群 %group_id%: uid=%user_id% content=%content%</debug>";
        public String groupNotMonitored = "<debug>[调试] 群 %group_id% 未在监听列表中</debug>";
        public String heartbeatTimeout = "<warning>[调试] 心跳超时: elapsed=%elapsed%s threshold=%threshold%s</warning>";
        public String dbInsert = "<debug>[调试-数据库] 写入消息: group=%group_id% user=%user_id% content=%content% row=%row% time=%time%ms</debug>";
        public String dbPool = "<debug>[调试-数据库] 连接池: active=%active% idle=%idle% waiting=%waiting%</debug>";
    }

    // 命令

    public CommandMessages command = new CommandMessages();

    @Configuration
    @Getter
    public static final class CommandMessages {
        public String addgroupDone = "<log>已添加群 %group_id% 到监听列表并已保存到配置文件</log>";
        public String delgroupDone = "<log>已从监听列表移除群 %group_id% 并已保存到配置文件</log>";
        public String delgroupNotFound = "<error>群 %group_id% 不在当前监听列表中</error>";
        public String reconnectDone = "<log>正在重新连接 Napcat WebSocket...</log>";
        public String sendNotMonitored = "<error>群 %group_id% 不在监听列表中，无法发送。</error>";
        public String sendConnecting = "<warning>WebSocket 未连接，消息待连接后发送。</warning>";
        public String sendDone = "<log>已向群 %group_id% 发送消息。</log>";
        public String debugToggledOn = "<log>调试模式已开启，技术信息将输出到后台和你的聊天框。</log>";
        public String debugToggledOff = "<warning>调试模式已关闭。</warning>";
        public String reloadDone = "<log>配置文件与语言文件已重载。</log>";
    }

    // 数据库

    public DatabaseMessages database = new DatabaseMessages();

    @Configuration
    @Getter
    public static final class DatabaseMessages {
        public String initializing = "<log>正在初始化数据库连接池...</log>";
        public String initialized = "<log>数据库连接池初始化完成。</log>";
        public String shutdown = "<warning>数据库连接池已关闭。</warning>";
        public String insertMessage = "<info>已保存群消息到数据库 [群=%group_id% | 用户=%user_id%] row=%row%</info>";
        public String insertError = "<error>保存群消息到数据库时出错: %message%</error>";
        public String connectError = "<error>数据库连接失败: %message%</error>";
        public String tableCreated = "<log>数据表已创建/已存在: %table%</log>";
        public String poolInitFailed = "<error>数据库连接池初始化失败。</error>";
        public String tableCreateFailed = "<error>创建数据表失败。</error>";
        public String insertFailed = "<error>插入消息到数据库失败。</error>";
        public String queryFailed = "<error>查询原始消息失败 [message_id=%message_id%]</error>";
    }

    // 内部

    public InternalMessages internal = new InternalMessages();

    @Configuration
    @Getter
    public static final class InternalMessages {
        public String commandRegisterFailed = "<error>注册命令失败！检查你的插件列表，是否有同名插件冲突？</error>";
        public String noListenGroupsConfigured = "<error>config.yml 中未配置任何监听群。</error>";
        public String addgroupAlreadyExists = "<error>群 %group_id% 已在监听列表中，无需重复添加。</error>";
        public String missingMessageKey = "<error>messages.yml 中缺少信息: %key%</error>";
        public String readMessageFailed = "<error>读取消息 %message% 失败。</error>";
        public String missingKeyFallback = "<missing: %key%>";
        public String logGroupMsgFormat = "[群: %group_id%] [用户: %user_id%] %content%";
        public String unknownSender = "未知用户";
    }

    // 消息分发

    public DispatchMessages dispatch = new DispatchMessages();

    @Configuration
    @Getter
    public static final class DispatchMessages {
        public String received = "<highlight>[MSG-DISPATCH] 收到群消息: group=%group_id% user=%user_id% segments=%segments%</highlight>";
        public String dispatching = "<highlight>[MSG-DISPATCH] 正在分发给监听器: group=%group_id% user=%user_id% content=%content%</highlight>";
        public String broadcasted = "<highlight>[QQ→GAME] QQ消息已成功广播到游戏内: group=%group_id% user=%sender%</highlight>";
        public String listenerError = "<error>[QQ→GAME] 广播器执行异常。</error>";
        public String notMonitored = "<highlight>[MSG-DISPATCH] 群 %group_id% 不在监听列表中，已忽略。</highlight>";
        public String selfSaved = "<highlight>[MSG-DISPATCH] 自身消息已入库: group=%group_id% message_id=%message_id%</highlight>";
        public String parseError = "<error>解析 Napcat 消息时出错。</error>";
    }

    // QQ→游戏 转发

    public QQMessages qq = new QQMessages();

    @Configuration
    @Getter
    public static final class QQMessages {
        /**
         * 游戏内消息框架，占位符 {@code <sender>} / {@code <content>} 为 Adventure 组件，
         * 颜色使用调色板标签（如 {@code <info>}、{@code <qq-name>}）。
         */
        public String messageFormat = "<info>[QQ]</info> <qq-name><sender></qq-name><info>: <content></info>";
        /**
         * 发送者悬浮信息模板，占位符：%qq_id% %time% %role%
         */
        public String messageHoverFormat = """
                <info>QQ: </info><white>%qq_id%</white>
                <info>时间: </info><white>%time%</white>
                <info>身份: </info><white>%role%</white>""";
        public String messageLog = "[QQ消息] [群=%group_id%] <%sender%> %message%";
    }

    // OB11 段展示
    // 每个展示词的文本与颜色分开配置：text 为纯文本（可含 %placeholders%），
    // color 支持十六进制（#RRGGBB）或 Minecraft 颜色名（如 gray），留空表示不额外着色。

    public SegmentMessages segment = new SegmentMessages();

    @Configuration
    @Getter
    public static final class SegmentMessages {
        public String imageText = "[图片]";
        public String imageColor = "#33CCFF";
        public String imageGifText = "[动画表情]";
        public String imageGifColor = "";
        public String imagePreviewHover = "点击预览图片";
        public String imagePreviewHoverColor = "gray";
        public String cardText = "[卡片消息]";
        public String cardColor = "#FFCCFF";
        public String cardPreviewHover = "点击进入网页";
        public String cardPreviewHoverColor = "gray";
        public String markdownText = "[Markdown消息]";
        public String markdownColor = "";
        public String unknownText = "[其它消息]";
        public String unknownColor = "";
        public String forwardText = "[转发消息]";
        public String forwardColor = "#0099FF";
        public String fileText = "[文件 %file_name%]";
        public String fileColor = "#FF99FF";
        public String atAllText = "@全体成员";
        public String atAllColor = "#0099CC";
        public String atPrefix = "@";
        /**
         * 回复前缀模板，占位符：%sender% %summary%，颜色使用调色板标签
         */
        public String replyFormat = "<info>[回复 </info><log>%sender%</log><info>: %summary%</info><info>]</info>";
        public String replyUnknownText = "[回复 未知消息]";
        public String replyUnknownColor = "gray";
    }
}
