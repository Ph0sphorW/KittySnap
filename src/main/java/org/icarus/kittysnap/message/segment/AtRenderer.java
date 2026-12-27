package org.icarus.kittysnap.message.segment;

import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.config.MessagesConfig;
import org.icarus.kittysnap.napcat.onebot.OB11MessageAt;

import java.util.function.LongFunction;

public class AtRenderer {

    public static Component render(LongFunction<String> memberName, OB11MessageAt at, MessageFormatter fmt) {
        MessagesConfig m = fmt.getMessages();
        if (at.isAtAll()) return fmt.styled(m.getSegment().getAtAllText(), m.getSegment().getAtAllColor());

        String target = at.getTarget();
        if (target == null || target.isEmpty()) return Component.empty();

        Component prefix = Component.text(m.getSegment().getAtPrefix());
        long uid = at.getTargetUserId();
        if (uid > 0) {
            String name = memberName.apply(uid);
            if (name != null) return prefix.append(Component.text(name));
        }
        return prefix.append(Component.text(target));
    }
}
