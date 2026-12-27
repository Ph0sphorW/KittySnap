package org.icarus.kittysnap.database;

import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.config.KittySnapConfig;

import java.util.Map;
import java.util.function.BiConsumer;

public final class DatabaseManager {
    private final ConfigurationManager cfg;
    private ConnectionPoolManager pool;
    private MessageRepository messages;
    private KittySnapConfig.Database activeSettings;
    private BiConsumer<String, Map<String, Object>> debug;

    public DatabaseManager(ConfigurationManager cfg) {
        this.cfg = cfg;
    }

    public synchronized boolean reload() {
        var settings = cfg.getConfig().getDatabase();
        if (settings.equals(activeSettings)) return true;
        cfg.log().fine("database.initializing");
        var next = new ConnectionPoolManager(cfg);
        var repository = new MessageRepository(cfg, next);
        if (!next.init() || !repository.createTable()) {
            next.shutdown();
            return false;
        }
        repository.setDebugConsumer(debug);
        if (pool != null) pool.shutdown();
        pool = next;
        messages = repository;
        activeSettings = settings;
        cfg.log().fine("database.initialized");
        return true;
    }

    public synchronized void shutdown() {
        if (pool != null) pool.shutdown();
        pool = null;
        messages = null;
        activeSettings = null;
        cfg.log().fine("database.shutdown");
    }

    public synchronized void setDebugConsumer(BiConsumer<String, Map<String, Object>> consumer) {
        debug = consumer;
        if (messages != null) messages.setDebugConsumer(consumer);
    }

    public synchronized boolean insertGroupMessage(long groupId, long userId, String nickname, String rawMessage,
                                                   long messageId, String messageSeq, long msgTime) {
        return messages != null && messages.insert(groupId, userId, nickname, rawMessage, messageId, messageSeq, msgTime);
    }

    public synchronized OriginalMessage queryOriginalMessage(long groupId, long messageId) {
        return messages == null ? null : messages.queryByMessageId(groupId, messageId);
    }
}
