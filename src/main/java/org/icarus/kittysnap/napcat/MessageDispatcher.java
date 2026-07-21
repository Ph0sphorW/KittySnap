package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.Setter;
import org.bukkit.plugin.java.JavaPlugin;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.database.DatabaseManager;
import org.icarus.kittysnap.utils.BuildResult;
import org.icarus.kittysnap.napcat.handler.SegmentHandler;
import org.icarus.kittysnap.napcat.onebot.OB11Message;
import org.icarus.kittysnap.utils.GroupEntry;

import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.BiConsumer;
import java.util.logging.Level;

public class MessageDispatcher {

    private final JavaPlugin plugin;
    private final ConfigurationManager cfg;
    private final CopyOnWriteArraySet<GroupEntry> groupListeners;
    @Setter
    private DatabaseManager databaseManager;
    @Setter
    private SegmentHandler segmentHandler;
    private BiConsumer<String, Object[]> debugConsumer;

    MessageDispatcher(JavaPlugin plugin, ConfigurationManager cfg, CopyOnWriteArraySet<GroupEntry> groupListeners) {
        this.plugin = plugin;
        this.cfg = cfg;
        this.groupListeners = groupListeners;
    }

    void setDebugConsumer(BiConsumer<String, Object[]> c) {
        this.debugConsumer = c;
    }

    private void debug(String key, Object... args) {
        if (debugConsumer != null) debugConsumer.accept(key, args);
    }

    void dispatch(String json) {
        try {
            JSONObject root = JSON.parseObject(json);
            debug("debug.msg-received", json);

            String postType = root.getString("post_type");
            if (!"group".equals(root.getString("message_type"))
                    || !("message".equals(postType) || "message_sent".equals(postType))) {
                debug("debug.msg-ignored", postType);
                return;
            }

            boolean isSelfSent = "message_sent".equals(postType);
            long groupId = root.getLongValue("group_id");
            if (groupId == 0) return;

            OB11Message napMsg = JSON.parseObject(json, OB11Message.class);
            napMsg.parseMessageSegments(root);

            cfg.logFine("dispatch.received", groupId, napMsg.getSenderId(), napMsg.getSegments().toString());

            // 自身发出的消息：转义后仅入库，不广播到游戏内
            if (isSelfSent) {
                if (databaseManager != null) {
                    BuildResult result = segmentHandler.buildDisplay(napMsg.getSegments(), groupId, databaseManager);
                    String displayContent = result.displayContent();
                    String nick = napMsg.getSender() != null ? napMsg.getSender().getDisplayName() : "";
                    databaseManager.insertGroupMessage(groupId, napMsg.getSenderId(), nick, displayContent,
                            napMsg.getMessageId(), napMsg.getMessageSeq(), napMsg.getTime());
                    cfg.logFine("dispatch.self-saved", groupId, napMsg.getMessageId());
                }
                return;
            }

            BuildResult result = segmentHandler.buildDisplay(napMsg.getSegments(), groupId, databaseManager);
            String displayContent = result.displayContent();
            java.util.List<net.kyori.adventure.text.Component> clickComps = result.hasClickComponents()
                    ? result.clickComponents() : null;

            // 下发
            boolean handled = false;
            for (GroupEntry entry : groupListeners) {
                if (entry.groupId() != groupId) continue;
                handled = true;
                long userId = napMsg.getSenderId();
                String nickname = napMsg.getSender() != null ? napMsg.getSender().getDisplayName() : String.valueOf(userId);

                cfg.logFine("dispatch.dispatching", groupId, userId, displayContent);
                debug("debug.msg-dispatched", groupId, userId, displayContent);

                org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        entry.listener().onGroupMessage(napMsg, groupId, userId, displayContent, clickComps);
                        cfg.logFine("dispatch.broadcasted", groupId, nickname);
                    } catch (Exception e) {
                        cfg.logWarning("dispatch.listener-error");
                        plugin.getLogger().log(Level.WARNING, "", e);
                    }
                });
            }

            // 仅监听群存储原始消息（供回复引用）
            if (handled && databaseManager != null) {
                saveMessage(groupId, napMsg);
            }

            if (!handled) {
                cfg.logFine("dispatch.not-monitored", groupId);
                cfg.logFine("group.unhandled-msg", groupId);
                debug("debug.group-not-monitored", groupId);
            }

        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, cfg.raw("dispatch.parse-error"), e);
        }
    }

    private void saveMessage(long groupId, OB11Message napMsg) {
        String nick = napMsg.getSender() != null ? napMsg.getSender().getDisplayName() : "";
        String raw = napMsg.getRawMessage() != null ? napMsg.getRawMessage() : "";
        databaseManager.insertGroupMessage(groupId, napMsg.getSenderId(), nick, raw,
                napMsg.getMessageId(), napMsg.getMessageSeq(), napMsg.getTime());
    }
}
