package org.icarus.kittysnap.message;

import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.config.KittySnapConfig;
import org.icarus.kittysnap.database.OriginalMessage;
import org.icarus.kittysnap.message.segment.ReplyRenderer;
import org.icarus.kittysnap.message.segment.SegmentRenderer;
import org.icarus.kittysnap.napcat.onebot.OB11Message;
import org.icarus.kittysnap.napcat.onebot.OB11MessageReply;

import java.util.function.LongFunction;

public record MessageRenderer(MessageFormatter fmt, KittySnapConfig.ChatForward options,
                              LongFunction<String> memberName, LongFunction<OriginalMessage> originalMessage) {
    public Component render(OB11Message message) {
        var renderer = new SegmentRenderer(fmt, options, memberName);
        var body = Component.text();
        long replyId = 0;
        for (var segment : message.getSegments()) {
            if (segment instanceof OB11MessageReply reply) {
                if (replyId == 0) replyId = reply.getReplyId();
            } else {
                body.append(renderer.render(segment, false));
            }
        }
        Component content = body.build();
        if (replyId <= 0) return content;

        Component prefix = ReplyRenderer.render(originalMessage.apply(replyId),
                options.getMaximumReplyingSummaryLength(), fmt);
        return fmt.plainText(content).isBlank() ? prefix : prefix.append(Component.space()).append(content);
    }
}
