package org.icarus.kittysnap.config;

import de.exlll.configlib.NameFormatters;
import de.exlll.configlib.YamlConfigurations;
import de.exlll.configlib.YamlConfigurationProperties;
import org.bukkit.plugin.java.JavaPlugin;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.message.MessageLogger;

import java.nio.file.Path;
import java.util.logging.Logger;

public final class ConfigurationManager {
    private final Path configPath;
    private final Path messagesPath;
    private final Logger logger;
    private final MessageLogger log;
    private final YamlConfigurationProperties properties = YamlConfigurationProperties.newBuilder()
            .setNameFormatter(NameFormatters.LOWER_KEBAB_CASE)
            .build();

    private record Snapshot(KittySnapConfig config, MessageFormatter formatter) {}
    private volatile Snapshot current;

    public ConfigurationManager(JavaPlugin plugin) {
        this(plugin.getDataFolder().toPath(), plugin.getLogger());
    }

    public ConfigurationManager(Path directory, Logger logger) {
        this.logger = logger;
        this.log = new MessageLogger(logger, this::formatter);
        boolean ignored = directory.toFile().mkdirs();
        configPath = directory.resolve("config.yml");
        messagesPath = directory.resolve("messages.yml");
        reload();
    }

    public void reload() {
        var config = YamlConfigurations.update(configPath, KittySnapConfig.class, properties);
        config.validate();
        var messages = YamlConfigurations.update(messagesPath, MessagesConfig.class, properties);
        current = new Snapshot(config, new MessageFormatter(messages, logger));
    }

    public KittySnapConfig getConfig() {
        return current.config();
    }

    public MessageFormatter formatter() {
        return current.formatter();
    }

    public MessageLogger log() {
        return log;
    }

    public void saveConfig() {
        YamlConfigurations.save(configPath, KittySnapConfig.class, getConfig(), properties);
    }
}
