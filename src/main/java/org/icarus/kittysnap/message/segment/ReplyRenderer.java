package org.icarus.kittysnap.message.segment;

import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.database.OriginalMessage;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.message.Placeholders;

public final class ReplyRenderer {
    private ReplyRenderer() {}

    public static Component render(OriginalMessage original, int maxLength, MessageFormatter fmt) {
        var segment = fmt.getMessages().getSegment();
        if (original == null) {
            return fmt.styled(segment.getReplyUnknownText(), segment.getReplyUnknownColor());
        }
        return fmt.component("segment.reply-format",
                Placeholders.of("sender", original.senderName(), "summary", original.summary(maxLength)));
    }
}
