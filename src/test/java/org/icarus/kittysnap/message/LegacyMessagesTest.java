package org.icarus.kittysnap.message;

import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.config.MessagesConfig;
import org.icarus.kittysnap.database.OriginalMessage;
import org.icarus.kittysnap.message.segment.FileRenderer;
import org.icarus.kittysnap.message.segment.ReplyRenderer;
import org.icarus.kittysnap.napcat.onebot.OB11MessageFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class LegacyMessagesTest {
    @Test
    void reloadMigratesLegacyYamlAndRendersImmediately(@TempDir Path directory) throws IOException {
        var cfg = new ConfigurationManager(directory, Logger.getAnonymousLogger());
        Path file = directory.resolve("messages.yml");
        Files.writeString(file, """
                segment:
                  reply-format: '<gray>[回复 </gray><#99FF99>%s</#99FF99><gray>: %s</gray><gray>]</gray>'
                  file-text: '[<#FF99FF>文件 %s</#FF99FF>]'
                qq:
                  message-log: '[群=%d] <%s> %s'
                command:
                  addgroup-done: '已加入 %d'
                websocket:
                  closed: '断开 %d %s'
                debug:
                  db-insert: 'group=%d user=%d content=%s row=%d time=%dms'
                internal:
                  missing-key-fallback: '<missing: %s>'
                """);
        cfg.reload();
        var fmt = cfg.formatter();
        var reply = ReplyRenderer.render(new OriginalMessage("小猫", "早安"), 6, fmt);
        var attachment = FileRenderer.render(new OB11MessageFile(Map.of("file", "<red>%s.txt")), fmt);
        assertAll(
                () -> assertEquals("[回复 小猫: 早安]", fmt.plainText(reply)),
                () -> assertEquals("[文件 <red>%s.txt]", fmt.plainText(attachment)),
                () -> assertEquals("[群=42] <white> /%sender% %s", fmt.raw("qq.message-log",
                        Map.of("message", "/%sender% %s", "sender", "white", "group_id", 42))),
                () -> assertEquals("已加入 42", fmt.raw("command.addgroup-done", Map.of("group_id", 42))),
                () -> assertEquals("断开 1000 OK", fmt.raw("websocket.closed", Map.of("reason", "OK", "code", 1000))),
                () -> assertEquals("group=1 user=2 content=猫 row=3 time=4ms", fmt.raw("debug.db-insert",
                        Map.of("time", 4, "row", 3, "content", "猫", "user_id", 2, "group_id", 1))),
                () -> assertEquals("<missing: nonexistent>", fmt.raw("nonexistent")),
                () -> assertTrue(Files.readString(file).contains("已加入 %group_id%")),
                () -> assertTrue(Files.readString(file).contains("<#99FF99>%sender%</#99FF99><gray>: %summary%</gray>"))
        );
    }

    @Test
    void supportsMixedAndIndexedPlaceholdersWithoutReparsingUserText() {
        var messages = new MessagesConfig();
        messages.segment.replyFormat = "%sender% → %s";
        messages.qq.messageLog = "%3$s / %2$s / %1$d / %2$s / 100%%";
        messages.debug.heartbeatTimeout = "%ds / %ds";
        var fmt = new MessageFormatter(messages, Logger.getAnonymousLogger());
        var original = new OriginalMessage("<red>%s", "%sender%\\");
        assertEquals("<red>%s → %sender%\\", fmt.plainText(ReplyRenderer.render(original, 20, fmt)));
        assertEquals("%s / Alice / 42 / Alice / 100%", fmt.raw("qq.message-log",
                Map.of("message", "%s", "sender", "Alice", "group_id", 42)));
        assertEquals("5s / 10s", fmt.raw("debug.heartbeat-timeout", Map.of("threshold", 10, "elapsed", 5)));
    }
}
