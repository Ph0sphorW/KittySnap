package org.icarus.kittysnap.message.segment;

import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.config.KittySnapConfig;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.napcat.onebot.*;

import java.util.function.LongFunction;

public record SegmentRenderer(MessageFormatter fmt, KittySnapConfig.ChatForward options,
                              LongFunction<String> memberName) {
    public Component render(OB11Segment segment, boolean preview) {
        var style = fmt.getMessages().getSegment();
        return switch (segment) {
            case OB11MessageText text -> Component.text(text.getText());
            case OB11MessageAt at -> AtRenderer.render(memberName, at, fmt);
            case OB11MessageFace face -> {
                String name = QQFaceMapper.getName(face.getFaceId());
                yield Component.text("[" + (name != null ? name : "表情" + face.getFaceId()) + "]");
            }
            case OB11MessageImage image -> preview
                    ? fmt.styled(style.getImageText(), style.getImageColor())
                    : ImageRenderer.render(image, fmt, Boolean.TRUE.equals(options.getParseImage()));
            case OB11MessageJson json -> preview
                    ? fmt.styled(style.getCardText(), style.getCardColor())
                    : CardRenderer.render(json, fmt);
            case OB11MessageForward forward -> preview
                    ? fmt.styled(style.getForwardText(), style.getForwardColor())
                    : ForwardRenderer.render(forward, this);
            case OB11MessageFile file -> FileRenderer.render(file, fmt);
            case OB11MessageMarkdown ignored -> fmt.styled(style.getMarkdownText(), style.getMarkdownColor());
            case OB11MessageUnknown ignored -> fmt.styled(style.getUnknownText(), style.getUnknownColor());
            default -> Component.empty();
        };
    }
}
