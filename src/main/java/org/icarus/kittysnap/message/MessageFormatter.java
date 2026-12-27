package org.icarus.kittysnap.message;

import lombok.Getter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.icarus.kittysnap.config.MessagesConfig;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

public final class MessageFormatter {
    private final Logger logger;
    @Getter
    private final MessagesConfig messages;
    private final MiniMessage miniMessage;
    private final PlainTextComponentSerializer plainText = PlainTextComponentSerializer.plainText();
    private final Map<String, String> messageMap = new HashMap<>();

    public MessageFormatter(MessagesConfig messages, Logger logger) {
        this.messages = messages;
        this.logger = logger;
        scanFields("", messages, MessagesConfig.class);
        this.miniMessage = buildMiniMessage();
    }

    private MiniMessage buildMiniMessage() {
        TagResolver.Builder builder = TagResolver.builder();
        if (messages.getColors() != null) {
            for (Field f : MessagesConfig.Colors.class.getFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() != String.class) continue;
                try {
                    String value = (String) f.get(messages.getColors());
                    TextColor color = parseColor(value);
                    if (color == null) continue;
                    // 自定义调色板标签优先于标准标签，允许覆盖 white/gold 等
                    builder.resolver(TagResolver.resolver(toKebab(f.getName()), Tag.styling(color)));
                } catch (Exception ignored) {
                }
            }
        }
        builder.resolvers(StandardTags.defaults());
        return MiniMessage.builder().tags(builder.build()).build();
    }

    private void scanFields(String prefix, Object instance, Class<?> clazz) {
        for (Field f : clazz.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            String name = toKebab(f.getName());
            String fullKey = prefix.isEmpty() ? name : prefix + "." + name;
            try {
                Object val = f.get(instance);
                if (val instanceof String s) {
                    messageMap.put(fullKey, s);
                } else if (val != null && f.getType().isAnnotationPresent(de.exlll.configlib.Configuration.class)) {
                    scanFields(fullKey, val, f.getType());
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static String toKebab(String camel) {
        StringBuilder sb = new StringBuilder();
        for (char c : camel.toCharArray()) {
            if (Character.isUpperCase(c)) {
                if (!sb.isEmpty()) sb.append('-');
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public Component component(String key) {
        return component(key, Map.of());
    }

    public Component component(String key, Map<String, Object> placeholders) {
        String template = resolveMessage(key);
        if (template == null) {
            String fallback = messages.getInternal().getMissingKeyFallback();
            String text = fallback != null ? fallback.replace("%key%", key) : "<missing: " + key + ">";
            return Component.text(text);
        }
        return format(template, placeholders);
    }

    /**
     * 获取带前缀的 Component
     */
    public Component prefixed(String key) {
        return prefixed(key, Map.of());
    }

    public Component prefixed(String key, Map<String, Object> placeholders) {
        String rawPrefix = messages.getPrefix();
        return deserialize(rawPrefix).append(Component.text(" ")).append(component(key, placeholders));
    }

    public String raw(String key) {
        return raw(key, Map.of());
    }

    public String raw(String key, Map<String, Object> placeholders) {
        return plainText(component(key, placeholders));
    }

    public Component format(String template, Map<String, Object> placeholders) {
        return Placeholders.apply(deserialize(template), placeholders);
    }

    public Component deserialize(String text, TagResolver... resolvers) {
        if (text == null || text.isEmpty()) return Component.empty();
        try {
            return resolvers != null && resolvers.length > 0
                    ? miniMessage.deserialize(text, resolvers)
                    : miniMessage.deserialize(text);
        } catch (Exception e) {
            return Component.text(text);
        }
    }

    /**
     * 将组件序列化为纯文本，用于日志输出或数据库存储
     */
    public String plainText(Component component) {
        return component == null ? "" : plainText.serialize(component);
    }

    /**
     * 按颜色配置渲染一段展示文本为组件。
     * color 支持十六进制（#RRGGBB）或 Minecraft 颜色名（如 gray），留空表示不着色。
     */
    public Component styled(String text, String color) {
        return styled(deserialize(text), color);
    }

    public Component styled(Component c, String color) {
        TextColor textColor = parseColor(color);
        return textColor == null ? c : c.colorIfAbsent(textColor);
    }

    /**
     * 解析颜色字符串：支持 #RRGGBB 或 Minecraft 颜色名，无法解析返回 null
     */
    public TextColor parseColor(String color) {
        if (color == null) return null;
        String spec = color.trim();
        if (spec.isEmpty()) return null;
        try {
            if (spec.startsWith("#")) {
                return TextColor.fromHexString(spec);
            }
            return NamedTextColor.NAMES.value(spec.toLowerCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

    private String resolveMessage(String key) {
        String template = messageMap.get(key);
        if (template == null) {
            logger.warning(() -> {
                String fallback = messages.getInternal().getMissingMessageKey();
                return fallback != null ? fallback.replace("%key%", key) : "Missing message key: " + key;
            });
        }
        return template;
    }
}
