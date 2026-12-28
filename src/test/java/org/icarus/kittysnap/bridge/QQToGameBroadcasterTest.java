package org.icarus.kittysnap.bridge;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.napcat.onebot.OB11Message;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class QQToGameBroadcasterTest {
    @Test
    void supportsLegacyAndNamedTemplatesWithoutParsingUserText(@TempDir Path directory) {
        var cfg = new ConfigurationManager(directory, Logger.getAnonymousLogger());
        var broadcaster = new QQToGameBroadcaster(cfg);
        var message = new OB11Message();
        message.setSender(new OB11Message.Sender());
        var content = Component.text("<gold>Hello").clickEvent(ClickEvent.runCommand("/example"));
        var line = broadcaster.format(message, "Alice", content);
        assertEquals("[QQ] Alice: <gold>Hello", cfg.formatter().plainText(line));
        assertTrue(hasClickEvent(line));

        cfg.formatter().getMessages().qq.messageFormat = "%s → %s";
        cfg.formatter().getMessages().qq.messageHoverFormat = "%d %s %s";
        var legacy = broadcaster.format(message, "Alice", content);
        assertEquals("Alice → <gold>Hello", cfg.formatter().plainText(legacy));
        assertTrue(hasClickEvent(legacy));

        cfg.formatter().getMessages().qq.messageFormat = "%sender% → %s";
        var mixed = broadcaster.format(message, "Alice", content);
        assertEquals("Alice → <gold>Hello", cfg.formatter().plainText(mixed));
        assertTrue(hasClickEvent(mixed));

        cfg.formatter().getMessages().qq.messageFormat = "%2$s / %1$s";
        var reordered = broadcaster.format(message, "Alice", content);
        assertEquals("<gold>Hello / Alice", cfg.formatter().plainText(reordered));
        assertTrue(hasClickEvent(reordered));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "\\", "/<white>", "\\<white>", "<white>", "消息\\", "C:\\temp\\cat", "%sender%"})
    void preservesLiteralMessageInGameAndLog(String text, @TempDir Path directory) {
        var cfg = new ConfigurationManager(directory, Logger.getAnonymousLogger());
        var fmt = cfg.formatter();
        var message = new OB11Message();
        var content = Component.text(text);
        fmt.getMessages().qq.messageFormat = "<white><sender></white> <white><content></white>";
        var line = new QQToGameBroadcaster(cfg).format(message, "white", content);
        assertAll(
                () -> assertEquals("white " + text, fmt.plainText(line)),
                () -> assertEquals("[QQ消息] [群=7] <white> " + text, fmt.raw("qq.message-log",
                        Map.of("group_id", 7, "sender", "white", "message", text))),
                () -> assertEquals("[QQ消息] [群=7] <Alice> " + text, fmt.raw("qq.message-log",
                        Map.of("group_id", 7, "sender", "Alice", "message", text)))
        );
    }

    @Test
    void consoleSwitchReloadsIndependentlyOfGameFormatting(@TempDir Path directory) {
        var logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        var handler = mock(Handler.class);
        logger.addHandler(handler);
        var cfg = new ConfigurationManager(directory, logger);
        var broadcaster = new QQToGameBroadcaster(cfg);
        var content = Component.text("/");
        broadcaster.logMessage(7, "Alice", content);
        verify(handler).publish(argThat(record -> record.getMessage().equals("[QQ消息] [群=7] <Alice> /")));

        cfg.getConfig().misc.logQqMessages = false;
        cfg.saveConfig();
        cfg.reload();
        clearInvocations(handler);
        broadcaster.logMessage(7, "Alice", content);
        verify(handler, never()).publish(any(LogRecord.class));
        var line = broadcaster.format(new OB11Message(), "Alice", content);
        assertEquals("[QQ] Alice: /", cfg.formatter().plainText(line));
    }

    private boolean hasClickEvent(Component component) {
        return component.clickEvent() != null || component.children().stream().anyMatch(this::hasClickEvent);
    }
}
