package org.icarus.kittysnap;

import lombok.Getter;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.icarus.kittysnap.bridge.ChatToGroupForwarder;
import org.icarus.kittysnap.bridge.GroupRegistry;
import org.icarus.kittysnap.bridge.QQToGameBroadcaster;
import org.icarus.kittysnap.command.KittySnapCommand;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.database.DatabaseManager;
import org.icarus.kittysnap.integration.ImagePreviewerIntegration;
import org.icarus.kittysnap.napcat.MessageDispatcher;
import org.icarus.kittysnap.napcat.NapcatWebSocketClient;
import org.slf4j.Logger;

import java.util.Map;
import java.util.function.BiConsumer;

public final class KittySnap extends JavaPlugin {

    @Getter
    private ConfigurationManager configManager;
    @Getter
    private NapcatWebSocketClient napcatClient;
    @Getter
    private ChatToGroupForwarder chatForwarder;
    @Getter
    private DatabaseManager databaseManager;
    @Getter
    private GroupRegistry groupRegistry;
    private MessageDispatcher dispatcher;

    public static Logger LOGGER;

    @Override
    public void onLoad() {
        LOGGER = getSLF4JLogger();
    }

    @Getter
    private boolean debugMode = false;

    public void setDebugMode(boolean debug) {
        this.debugMode = debug;
        BiConsumer<String, Map<String, Object>> consumer = debug ? this::showDebug : null;
        dispatcher.setDebugConsumer(consumer);
        databaseManager.setDebugConsumer(consumer);
    }

    private void showDebug(String key, Map<String, Object> placeholders) {
        var formatter = configManager.formatter();
        Component line = formatter.component(key, placeholders);
        getLogger().info("[DEBUG] " + formatter.plainText(line));
        Bukkit.getScheduler().runTask(this, () -> Bukkit.getOnlinePlayers().stream()
                .filter(player -> player.hasPermission("kittysnap.admin"))
                .forEach(player -> player.sendMessage(line)));
    }

    public boolean reload() {
        var previous = configManager.getConfig().getNapcat();
        configManager.reload();
        chatForwarder.reload();
        groupRegistry.reload();
        boolean databaseReady = databaseManager.reload();
        if (!previous.equals(configManager.getConfig().getNapcat())) {
            napcatClient.reconnect();
        }
        if (databaseReady) configManager.log().info("plugin.config-reloaded");
        return databaseReady;
    }

    @Override
    public void onEnable() {
        configManager = new ConfigurationManager(this);
        LOGGER.info("KittySnap - Easy Napcat forwarder");
        LOGGER.info("Made by Ph0sphorW with ❤");

        groupRegistry = new GroupRegistry(configManager);
        if (groupRegistry.groups().isEmpty()) configManager.log().warning("internal.no-listen-groups-configured");
        databaseManager = new DatabaseManager(configManager);
        databaseManager.reload();
        ImagePreviewerIntegration.init();

        napcatClient = new NapcatWebSocketClient(this, configManager);
        var broadcaster = new QQToGameBroadcaster(configManager);
        dispatcher = new MessageDispatcher(configManager, groupRegistry, databaseManager,
                napcatClient::memberName, (message, content) -> Bukkit.getScheduler().runTask(this, () -> {
                    if (!groupRegistry.groups().contains(message.getGroupId())) return;
                    try {
                        broadcaster.onGroupMessage(message, content);
                    } catch (Exception error) {
                        configManager.log().warning("dispatch.listener-error", error, Map.of());
                    }
                }));

        new KittySnapCommand(this, configManager).register();

        chatForwarder = new ChatToGroupForwarder(napcatClient, configManager, this);
        getServer().getPluginManager().registerEvents(chatForwarder, this);
        napcatClient.connect(dispatcher::dispatch);
    }

    @Override
    public void onDisable() {
        if (chatForwarder != null) {
            chatForwarder.shutdown();
        }
        if (napcatClient != null) {
            napcatClient.disconnect();
            napcatClient = null;
        }
        if (databaseManager != null) {
            databaseManager.shutdown();
            databaseManager = null;
        }
        if (configManager != null) {
            LOGGER.info("See you next time!");
        }
    }
}
