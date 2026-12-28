package org.icarus.kittysnap.config;

import de.exlll.configlib.YamlConfigurationProperties;
import de.exlll.configlib.YamlConfigurations;
import org.icarus.kittysnap.message.Placeholders;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Compose;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.ScalarNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

final class MessageMigration {
    private MessageMigration() {}

    static MessagesConfig load(Path file, YamlConfigurationProperties properties, Logger logger) {
        if (Files.notExists(file)) {
            return YamlConfigurations.update(file, MessagesConfig.class, properties);
        }
        // update 会重新序列化整个文件。已有文件只读取，缺少的字段使用默认值。
        var original = YamlConfigurations.load(file, MessagesConfig.class, properties);
        try {
            String source = Files.readString(file);
            String migrated = migrate(source);
            if (source.equals(migrated)) return original;

            Path temp = Files.createTempFile(file.getParent(), "messages-", ".tmp");
            try {
                Files.writeString(temp, migrated);
                var result = YamlConfigurations.load(temp, MessagesConfig.class, properties);
                if (!Files.readString(file).equals(source)) {
                    throw new IOException("迁移期间 messages.yml 已被修改");
                }
                Path backup = file.resolveSibling("messages.yml.bak");
                if (Files.notExists(backup)) Files.copy(file, backup);
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                logger.info("已迁移 messages.yml 的旧版占位符，首次迁移前的备份位于 " + backup);
                return result;
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException | RuntimeException error) {
            logger.log(Level.WARNING, "无法迁移 messages.yml，继续兼容读取原模板", error);
            return original;
        }
    }

    private static String migrate(String source) {
        var yaml = new Compose(LoadSettings.builder().setUseMarks(true).build());
        if (!(yaml.composeString(source).orElse(null) instanceof MappingNode root)) return source;

        // 只改已知的消息字段。跳过共享锚点，避免一个字段的参数名影响其他引用者。
        var output = new StringBuilder();
        int cursor = 0;
        for (var section : root.getValue()) {
            if (!(section.getKeyNode() instanceof ScalarNode name)
                    || !(section.getValueNode() instanceof MappingNode fields)
                    || fields.getAnchor().isPresent()) continue;
            for (var field : fields.getValue()) {
                if (!(field.getKeyNode() instanceof ScalarNode key)
                        || !(field.getValueNode() instanceof ScalarNode value)
                        || value.getAnchor().isPresent() || !value.getValue().contains("%")) continue;
                String defaults = MessagesConfig.defaultTemplate(name.getValue() + "." + key.getValue());
                if (defaults == null) continue;

                // SnakeYAML 用 Unicode 码点定位，Java 的字符串下标是 UTF-16。
                int start = source.offsetByCodePoints(0, value.getStartMark().orElseThrow().getIndex());
                int end = source.offsetByCodePoints(0, value.getEndMark().orElseThrow().getIndex());
                if (source.charAt(start) == '|' || source.charAt(start) == '>') {
                    // 保留块标量首行的样式和行尾注释。
                    int newline = source.indexOf('\n', start);
                    if (newline < 0 || newline >= end) continue;
                    start = newline + 1;
                }
                String raw = source.substring(start, end);
                String updated = Placeholders.migrate(raw, defaults);
                if (updated.equals(raw)) continue;
                output.append(source, cursor, start).append(updated);
                cursor = end;
            }
        }
        return cursor == 0 ? source : output.append(source, cursor, source.length()).toString();
    }
}
