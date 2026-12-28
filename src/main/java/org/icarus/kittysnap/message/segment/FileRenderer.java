package org.icarus.kittysnap.message.segment;

import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.napcat.onebot.OB11MessageFile;
import org.icarus.kittysnap.message.Placeholders;

public class FileRenderer {

    public static Component render(OB11MessageFile file, MessageFormatter fmt) {
        var seg = fmt.getMessages().getSegment();
        Component text = fmt.component("segment.file-text", Placeholders.of("file_name", file.getFileName()));
        return fmt.styled(text, seg.getFileColor());
    }
}
