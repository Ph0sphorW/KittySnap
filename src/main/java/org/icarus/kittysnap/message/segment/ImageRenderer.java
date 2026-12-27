package org.icarus.kittysnap.message.segment;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.napcat.onebot.OB11MessageImage;
import org.icarus.kittysnap.integration.ImagePreviewerIntegration;

public class ImageRenderer {

    private static final int HOVER_MAX = 60;

    public static Component render(OB11MessageImage img, MessageFormatter fmt, boolean parseImage) {
        var seg = fmt.getMessages().getSegment();
        String url = img.getUrl();
        String summary = img.getSummary();
        boolean isGif = summary != null && !summary.isEmpty();

        if (url == null || url.isEmpty() || !parseImage) {
            String text = isGif ? seg.getImageGifText() : seg.getImageText();
            String color = isGif ? seg.getImageGifColor() : seg.getImageColor();
            return fmt.styled(text, color);
        }
        if (ImagePreviewerIntegration.isAvailable()) {
            return fmt.styled(seg.getImageText(), seg.getImageColor())
                    .hoverEvent(HoverEvent.showText(
                            fmt.styled(seg.getImagePreviewHover(), seg.getImagePreviewHoverColor())))
                    .clickEvent(ClickEvent.callback(audience -> {
                        if (!(audience instanceof Player player)) return;
                        ImagePreviewerIntegration.previewForPlayer(url, player);
                    }));
        }

        String hoverUrl = url.length() <= HOVER_MAX ? url : url.substring(0, HOVER_MAX) + "...";
        var hoverBuilder = Component.text();
        TextColor hoverColor = fmt.parseColor(seg.getImagePreviewHoverColor());
        if (hoverColor != null) hoverBuilder.color(hoverColor);
        Component hover = hoverBuilder
                .append(Component.text(seg.getImagePreviewHover()))
                .append(Component.newline())
                .append(Component.text(hoverUrl, NamedTextColor.DARK_GRAY))
                .build();
        return fmt.styled(seg.getImageText(), seg.getImageColor())
                .hoverEvent(HoverEvent.showText(hover))
                .clickEvent(ClickEvent.runCommand("/imagepreviewer preview " + url));
    }
}
