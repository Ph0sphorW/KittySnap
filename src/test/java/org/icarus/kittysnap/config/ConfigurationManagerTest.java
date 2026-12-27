package org.icarus.kittysnap.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ConfigurationManagerTest {
    @Test
    void reloadPublishesFreshMessagesAndKeepsPreviousFormatterIntact(@TempDir Path dir) throws IOException {
        var cfg = new ConfigurationManager(dir, Logger.getAnonymousLogger());
        var old = cfg.formatter();
        var original = old.raw("plugin.disabled");
        Files.writeString(dir.resolve("messages.yml"), "plugin:\n  disabled: '<info>再见</info>'\n");
        cfg.reload();

        assertEquals("再见", cfg.formatter().raw("plugin.disabled"));
        assertEquals(original, old.raw("plugin.disabled"));
        assertFalse(cfg.formatter().raw("debug.db-insert").contains("<missing"));
        assertFalse(cfg.formatter().raw("debug.db-pool").contains("<missing"));
    }
}
