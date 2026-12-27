package org.icarus.kittysnap.message.segment;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.icarus.kittysnap.napcat.onebot.OB11MessageForward;
import org.icarus.kittysnap.napcat.onebot.OB11Segment;
import org.icarus.kittysnap.napcat.onebot.OB11Message;

import java.util.List;

public class ForwardRenderer {

    private static final TextColor NAME_COLOR = TextColor.color(0x0099FF);

    public static Component render(OB11MessageForward forwardedMessage, SegmentRenderer renderer) {
        var fmt = renderer.fmt();
        var seg = fmt.getMessages().getSegment();
        int previewLines = renderer.options().getMaximumForwardingSummaryLines();

        String id = forwardedMessage.getDataString("id");
        if (id == null || id.isEmpty()) return fmt.styled(seg.getForwardText(), seg.getForwardColor());

        JSONArray msgs = forwardedMessage.getMessages();
        if (msgs == null || msgs.isEmpty()) return fmt.styled(seg.getForwardText(), seg.getForwardColor());

        // 昵称颜色跟随 forward-color 配置
        TextColor nameColor = fmt.parseColor(seg.getForwardColor());
        if (nameColor == null) nameColor = NAME_COLOR;

        // 构建 hover 预览
        Component preview = Component.empty();
        int limit = Math.min(msgs.size(), previewLines);
        for (int i = 0; i < limit; i++) {
            JSONObject message = msgs.getJSONObject(i);
            JSONObject sender = message.getJSONObject("sender");
            String name = sender != null ? sender.getString("nickname") : "QQ用户";

            Component line = Component.empty()
                    .append(Component.text(name).color(nameColor))
                    .append(Component.text(": "))
                    .append(grayWrap(renderContent(message.getJSONArray("message"), renderer)));
            preview = preview.append(line);
            if (i != limit - 1) preview = preview.append(Component.newline());
        }
        if (msgs.size() > previewLines) {
            preview = preview.append(Component.newline())
                    .append(grayWrap(Component.text("... 共" + msgs.size() + "条消息")));
        }

        return fmt.styled(seg.getForwardText(), seg.getForwardColor())
                .hoverEvent(HoverEvent.showText(preview));
    }

    /**
     * 将子组件包在灰色容器中，未显式着色的文本会继承灰色
     */
    private static Component grayWrap(Component child) {
        return Component.text().color(NamedTextColor.GRAY).append(child).build();
    }

    private static Component renderContent(JSONArray content, SegmentRenderer renderer) {
        if (content == null || content.isEmpty()) return Component.empty();
        List<OB11Segment> segments = OB11Message.getOB11Segments(content);
        Component rendered = Component.empty();
        for (OB11Segment s : segments) {
            rendered = rendered.append(renderer.render(s, true));
        }
        return rendered;
    }
}
