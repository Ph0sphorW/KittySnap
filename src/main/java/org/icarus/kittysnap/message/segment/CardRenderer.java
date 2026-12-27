package org.icarus.kittysnap.message.segment;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.napcat.onebot.OB11MessageJson;

public class CardRenderer {

    private static final int HOVER_MAX = 60;

    public static Component render(OB11MessageJson segment, MessageFormatter fmt) {
        var segmentMsgs = fmt.getMessages().getSegment();
        Component cardText = fmt.styled(segmentMsgs.getCardText(), segmentMsgs.getCardColor());

        String raw = segment.getDataString("data");
        if (raw == null || raw.isEmpty()) return cardText;

        String url = extractUrl(raw);
        if (url == null) return cardText;

        String hoverUrl = url.length() <= HOVER_MAX ? url : url.substring(0, HOVER_MAX) + "...";
        var hoverBuilder = Component.text();
        TextColor hoverColor = fmt.parseColor(segmentMsgs.getCardPreviewHoverColor());
        if (hoverColor != null) hoverBuilder.color(hoverColor);
        Component hover = hoverBuilder
                .append(Component.text(segmentMsgs.getCardPreviewHover()))
                .append(Component.text(hoverUrl))
                .build();

        return cardText
                .hoverEvent(HoverEvent.showText(hover))
                .clickEvent(ClickEvent.openUrl(url));
    }

    private static final String[] URL_FIELDS = {"qqdocurl", "url", "jumpUrl", "link", "jump_url"};

    /**
     * 从卡片 JSON 字符串中提取第一个可用的链接
     */
    private static String extractUrl(String raw) {
        try {
            JSONObject root = JSON.parseObject(raw);
            JSONObject meta = root.getJSONObject("meta");
            if (meta == null) return tryPickUrl(root);

            // 遍历 URL
            for (String key : meta.keySet()) {
                JSONObject obj = meta.getJSONObject(key);
                if (obj == null) continue;

                String url = tryPickUrl(obj);
                if (url != null) return url;
            }

            return tryPickUrl(root);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String tryPickUrl(JSONObject obj) {
        for (String field : URL_FIELDS) {
            String v = obj.getString(field);
            if (v != null && (v.startsWith("http://") || v.startsWith("https://"))) return v;
        }
        return null;
    }
}
