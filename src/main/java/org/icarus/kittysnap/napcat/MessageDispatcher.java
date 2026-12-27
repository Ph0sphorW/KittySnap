package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSONObject;
import lombok.Setter;
import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.bridge.GroupRegistry;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.database.DatabaseManager;
import org.icarus.kittysnap.message.MessageRenderer;
import org.icarus.kittysnap.napcat.onebot.OB11Message;
import org.icarus.kittysnap.napcat.onebot.OB11MessageAt;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import static org.icarus.kittysnap.message.Placeholders.of;

public final class MessageDispatcher {
    private final ConfigurationManager cfg;
    private final GroupRegistry groups;
    private final DatabaseManager database;
    private final BiFunction<Long, Long, CompletableFuture<String>> lookup;
    private final BiConsumer<OB11Message, Component> broadcast;
    @Setter
    private volatile BiConsumer<String, Map<String, Object>> debugConsumer;

    public MessageDispatcher(ConfigurationManager cfg, GroupRegistry groups, DatabaseManager database,
                             BiFunction<Long, Long, CompletableFuture<String>> lookup,
                             BiConsumer<OB11Message, Component> broadcast) {
        this.cfg = cfg;
        this.groups = groups;
        this.database = database;
        this.lookup = lookup;
        this.broadcast = broadcast;
    }

    private void debug(String key, Map<String, Object> placeholders) {
        var consumer = debugConsumer;
        if (consumer != null) consumer.accept(key, placeholders);
    }

    public void dispatch(JSONObject event, String raw) {
        try {
            debug("debug.msg-received", of("json", raw));
            String type = event.getString("post_type");
            boolean self = "message_sent".equals(type);
            if (!"group".equals(event.getString("message_type")) || !(self || "message".equals(type))) {
                debug("debug.msg-ignored", of("type", type));
                return;
            }
            long groupId = event.getLongValue("group_id");
            if (groupId == 0) return;
            if (!self && !groups.groups().contains(groupId)) {
                cfg.log().fine("dispatch.not-monitored", of("group_id", groupId));
                debug("debug.group-not-monitored", of("group_id", groupId));
                return;
            }

            OB11Message message = event.toJavaObject(OB11Message.class);
            message.parseMessageSegments(event);
            cfg.log().fine("dispatch.received", of("group_id", groupId,
                    "user_id", message.getSenderId(), "segments", message.getSegments()));

            Component content = render(message);
            String plain = cfg.formatter().plainText(content);
            if (!self) {
                var details = of("group_id", groupId, "user_id", message.getSenderId(), "content", plain);
                cfg.log().fine("dispatch.dispatching", details);
                debug("debug.msg-dispatched", details);
                broadcast.accept(message, content);
            }
            String nick = message.getSender() == null ? "" : message.getSender().getDisplayName();
            String original = message.getRawMessage() == null ? "" : message.getRawMessage();
            boolean saved = database.insertGroupMessage(groupId, message.getSenderId(), nick, self ? plain : original,
                    message.getMessageId(), message.getMessageSeq(), message.getTime());
            if (self && saved) {
                cfg.log().fine("dispatch.self-saved", of("group_id", groupId, "message_id", message.getMessageId()));
            }
        } catch (Exception error) {
            cfg.log().warning("dispatch.parse-error", error, Map.of());
        }
    }

    private Component render(OB11Message message) {
        long group = message.getGroupId();
        var names = new HashMap<Long, CompletableFuture<String>>();
        for (var segment : message.getSegments()) {
            if (segment instanceof OB11MessageAt at && at.getTargetUserId() > 0) {
                names.computeIfAbsent(at.getTargetUserId(), id -> lookup.apply(group, id));
            }
        }
        var renderer = new MessageRenderer(cfg.formatter(), cfg.getConfig().getChatForward(),
                id -> names.computeIfAbsent(id, key -> lookup.apply(group, key)).join(),
                id -> database.queryOriginalMessage(group, id));
        return renderer.render(message);
    }
}
