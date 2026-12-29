package org.icarus.kittysnap.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ConfigurationManagerTest {
    @Test
    void reloadPublishesFreshMessagesAndKeepsPreviousFormatterIntact(@TempDir Path dir) throws IOException {
        var cfg = new ConfigurationManager(dir, Logger.getAnonymousLogger());
        var old = cfg.formatter();
        var original = old.raw("plugin.config-reloaded");
        Files.writeString(dir.resolve("messages.yml"), "plugin:\n  config-reloaded: '<info>已更新</info>'\n");
        cfg.reload();

        assertEquals("已更新", cfg.formatter().raw("plugin.config-reloaded"));
        assertEquals(original, old.raw("plugin.config-reloaded"));
        assertFalse(Files.exists(dir.resolve("messages.yml.bak")));
        assertFalse(cfg.formatter().raw("debug.db-insert").contains("<missing"));
        assertFalse(cfg.formatter().raw("debug.db-pool").contains("<missing"));
    }

    @Test
    void migratesOnlyTemplateTokensAndPreservesOriginalFileLayout(@TempDir Path dir) throws IOException {
        var file = dir.resolve("messages.yml");
        var backup = dir.resolve("messages.yml.bak");
        String original = """
                # 🐾 我的配色 %s
                colors:
                  info: '#765432'
                qq:
                  message-format: '<gradient:#ff99aa:#66ddff>%s</gradient> 说：<white>%s</white>' # %s
                  message-hover-format: |- # 保留 %s
                    🎵 QQ：%d
                    时间：%s
                    身份：%s
                  message-log: "%3$s — %2$s @ %1$d"
                segment:
                  reply-format: '<info>%sender%</info> 说 %s，原样 %%s'
                custom:
                  unknown: '保留 %s %d'
                """.replace("\n", "\r\n");
        Files.writeString(file, original);
        var cfg = new ConfigurationManager(dir, Logger.getAnonymousLogger());
        String expected = original.replace(">%s</gradient>", "><sender></gradient>")
                .replace(">%s</white>", "><content></white>")
                .replace("QQ：%d", "QQ：%qq_id%")
                .replace("时间：%s", "时间：%time%")
                .replace("身份：%s", "身份：%role%")
                .replace("%3$s — %2$s @ %1$d", "%message% — %sender% @ %group_id%")
                .replace("说 %s，", "说 %summary%，");
        assertEquals(original, Files.readString(backup));
        assertEquals(expected, Files.readString(file));
        assertEquals("#765432", cfg.formatter().getMessages().getColors().getInfo());
        assertTrue(cfg.formatter().getMessages().getQq().getMessageFormat().contains("<content>"));

        Files.setLastModifiedTime(file, FileTime.fromMillis(1600000000000L));
        FileTime timestamp = Files.getLastModifiedTime(file);
        cfg.reload();
        assertEquals(timestamp, Files.getLastModifiedTime(file));
        assertEquals(expected, Files.readString(file));
        assertEquals(original, Files.readString(backup));
    }

    @Test
    void existingBackupIsNotOverwritten(@TempDir Path dir) throws IOException {
        var file = dir.resolve("messages.yml");
        var backup = dir.resolve("messages.yml.bak");
        Files.writeString(backup, "原始备份");
        Files.writeString(file, "segment:\n  file-text: '附件 %s'\n");
        new ConfigurationManager(dir, Logger.getAnonymousLogger());
        assertEquals("segment:\n  file-text: '附件 %file_name%'\n", Files.readString(file));
        assertEquals("原始备份", Files.readString(backup));
    }

    @Test
    void clampsOfflineQueueSettingsAndKeepsDefaults() {
        var defaults = new KittySnapConfig();
        assertEquals(200, defaults.napcat.maxOfflineMessages);
        assertEquals(300, defaults.napcat.offlineMessageTtlSeconds);
        assertEquals(100, defaults.napcat.replayIntervalMs);

        defaults.napcat.maxOfflineMessages = -1;
        defaults.napcat.offlineMessageTtlSeconds = 0;
        defaults.napcat.replayIntervalMs = -1;
        defaults.validate();
        assertEquals(0, defaults.napcat.maxOfflineMessages);
        assertEquals(1, defaults.napcat.offlineMessageTtlSeconds);
        assertEquals(0, defaults.napcat.replayIntervalMs);

        defaults.napcat.maxOfflineMessages = Integer.MAX_VALUE;
        defaults.napcat.offlineMessageTtlSeconds = Integer.MAX_VALUE;
        defaults.napcat.replayIntervalMs = Integer.MAX_VALUE;
        defaults.validate();
        assertEquals(10_000, defaults.napcat.maxOfflineMessages);
        assertEquals(86_400, defaults.napcat.offlineMessageTtlSeconds);
        assertEquals(60_000, defaults.napcat.replayIntervalMs);
    }
}
