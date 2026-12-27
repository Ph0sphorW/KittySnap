package org.icarus.kittysnap.bridge;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.icarus.kittysnap.KittySnap;
import org.icarus.kittysnap.napcat.NapcatWebSocketClient;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.config.KittySnapConfig;

import java.util.List;

import static org.icarus.kittysnap.message.Placeholders.of;

/**
 * 将玩家聊天消息转发到 {@code chat-forward.target-groups} 中指定的 QQ 群 <p>
 * 如果 {@code target-groups} 为空，则转发到配置 {@code groups} 中的所有群
 */
public class ChatToGroupForwarder implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final NapcatWebSocketClient napcatClient;
    private final ConfigurationManager cfg;
    private final KittySnap plugin;
    private MessageBatcher batcher;
    private KittySnapConfig.ChatForward options;

    public ChatToGroupForwarder(NapcatWebSocketClient napcatClient, ConfigurationManager cfg, KittySnap plugin) {
        this.napcatClient = napcatClient;
        this.cfg = cfg;
        this.plugin = plugin;
        reload();
    }

    public synchronized void reload() {
        shutdown();
        options = cfg.getConfig().getChatForward();
        var batching = options.getBatching();
        if (options.isEnabled() && batching.isEnabled()) {
            var targets = options.getTargetGroups();
            batcher = new MessageBatcher(plugin, batching.getMaxBatchSize(), batching.getMaxBatchInterval(),
                    batch -> send(targets, String.join("\n", batch)));
        }
        cfg.log().info(options.isEnabled() ? "chat-forward.enabled" : "chat-forward.disabled");
    }

    public synchronized void shutdown() {
        if (batcher != null) batcher.close();
        batcher = null;
        options = null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public synchronized void onPlayerChat(AsyncChatEvent event) {
        if (options == null || !options.isEnabled()) return;

        Player player = event.getPlayer();
        String format = options.getFormat();
        String prefix = options.getChatPrefix();

        // Component 转纯文本
        String displayName = PLAIN.serialize(player.displayName());
        String message = PLAIN.serialize(event.message());

        // 仅匹配前缀的消息才转发
        if (!prefix.isEmpty()) {
            if (!message.startsWith(prefix)) return;
            message = message.substring(prefix.length()).trim();
            if (message.isEmpty()) return;
        }

        String forwardText = String.format(format, displayName, message);

        if (batcher != null) {
            batcher.add(forwardText);
        } else {
            send(options.getTargetGroups(), forwardText);
        }

        cfg.log().fine("chat-forward.forwarded", of("player", player.getName(), "message", forwardText));
    }

    private void send(List<Long> targets, String text) {
        Iterable<Long> groups = targets.isEmpty() ? plugin.getGroupRegistry().groups() : targets;
        for (long groupId : groups) {
            napcatClient.sendGroupMessage(groupId, text);
        }
    }
}
