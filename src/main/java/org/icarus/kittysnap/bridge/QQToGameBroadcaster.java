package org.icarus.kittysnap.bridge;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.icarus.kittysnap.napcat.onebot.OB11Message;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static org.icarus.kittysnap.message.Placeholders.of;

public class QQToGameBroadcaster {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private static final String DEFAULT_HOVER_FORMAT = """
            <info>QQ: </info><white>%qq_id%</white>
            <info>时间: </info><white>%time%</white>
            <info>身份: </info><white>%role%</white>""";

    private static final String DEFAULT_MESSAGE_FORMAT =
            "<info>[QQ]</info> <qq-name><sender></qq-name><info>: <content></info>";

    private static final String SENDER = "sender";
    private static final String CONTENT = "content";

    private static final String CONTENT_STYLE_PROBE = "\uE000";

    private final ConfigurationManager cfg;

    public QQToGameBroadcaster(ConfigurationManager cfg) {
        this.cfg = cfg;
    }

    public void onGroupMessage(OB11Message message, Component content) {
        String name = message.getSender() == null ? null : message.getSender().getDisplayName();
        if (name == null) name = String.valueOf(message.getSenderId());
        Component line = format(message, name, content);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(line);
        }
        logMessage(message.getGroupId(), name, content);
    }

    void logMessage(long groupId, String name, Component content) {
        if (!cfg.getConfig().getMisc().isLogQqMessages()) return;
        cfg.log().info("qq.message-log", of("group_id", groupId,
                "sender", name, "message", cfg.formatter().plainText(content)));
    }

    Component format(OB11Message message, String displayName, Component content) {
        OB11Message.Sender sender = message.getSender();
        long qqId = sender != null && sender.getUserId() != 0 ? sender.getUserId() : message.getSenderId();
        String role = sender != null && sender.getRole() != null ? sender.getRole() : "member";
        String timeStr = TIME_FMT.format(Instant.ofEpochSecond(message.getTime()));

        String roleDisplay = switch (role) {
            case "owner" -> "群主";
            case "admin" -> "管理员";
            default -> "群成员";
        };

        var qqMessages = cfg.formatter().getMessages().getQq();
        String hoverTemplate = qqMessages != null ? qqMessages.getMessageHoverFormat() : null;
        if (hoverTemplate == null || hoverTemplate.isBlank()) {
            hoverTemplate = DEFAULT_HOVER_FORMAT;
        }
        Component hover;
        try {
            hover = cfg.formatter().format(toHoverTemplate(hoverTemplate),
                    of("qq_id", qqId, "time", timeStr, "role", roleDisplay));
        } catch (Exception e) {
            hover = Component.text("QQ: " + qqId + "\n时间: " + timeStr + "\n身份: " + roleDisplay);
        }

        Component senderComponent = Component.text(displayName)
                .hoverEvent(HoverEvent.showText(hover));

        String formatTemplate = qqMessages != null ? qqMessages.getMessageFormat() : null;
        if (formatTemplate == null || formatTemplate.isBlank()) {
            formatTemplate = DEFAULT_MESSAGE_FORMAT;
        }
        String placeholderTemplate = toPlaceholderTemplate(formatTemplate);
        return cfg.formatter().deserialize(placeholderTemplate,
                TagResolver.resolver(SENDER, Tag.inserting(senderComponent)),
                TagResolver.resolver(CONTENT, Tag.inserting(wrapWithTemplateColor(placeholderTemplate, content))));
    }

    private Component wrapWithTemplateColor(String formatTemplate, Component content) {
        TextColor color = probeContentColor(formatTemplate);
        if (color == null) return content;
        return Component.text().color(color).append(content).build();
    }

    @Nullable
    private TextColor probeContentColor(String formatTemplate) {
        String probeTemplate = formatTemplate.replace("<" + CONTENT + ">", CONTENT_STYLE_PROBE);
        if (probeTemplate.equals(formatTemplate)) return null;
        return findProbeColor(cfg.formatter().deserialize(probeTemplate));
    }

    private static TextColor findProbeColor(Component root) {
        if (root instanceof TextComponent text && text.content().contains(CONTENT_STYLE_PROBE)) {
            return text.color();
        }
        for (Component child : root.children()) {
            TextColor color = findProbeColor(child);
            if (color != null) return color;
        }
        return null;
    }

    private static String toHoverTemplate(String template) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("%[ds]").matcher(template);
        String[] tokens = {"%qq_id%", "%time%", "%role%"};
        StringBuilder sb = new StringBuilder();
        int index = 0;
        while (matcher.find() && index < tokens.length) {
            matcher.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(tokens[index++]));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static String toPlaceholderTemplate(String template) {
        int first = template.indexOf("%s");
        if (first < 0) return template;
        int second = template.indexOf("%s", first + 2);
        StringBuilder sb = new StringBuilder(template);
        if (second >= 0) {
            sb.replace(second, second + 2, "<" + CONTENT + ">");
        }
        sb.replace(first, first + 2, "<" + SENDER + ">");
        return sb.toString();
    }
}
