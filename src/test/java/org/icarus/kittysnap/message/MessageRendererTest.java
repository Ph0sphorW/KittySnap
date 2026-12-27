package org.icarus.kittysnap.message;

import com.alibaba.fastjson2.JSON;
import net.kyori.adventure.text.Component;
import org.icarus.kittysnap.config.KittySnapConfig;
import org.icarus.kittysnap.config.MessagesConfig;
import org.icarus.kittysnap.database.OriginalMessage;
import org.icarus.kittysnap.napcat.onebot.OB11Message;
import org.junit.jupiter.api.Test;

import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MessageRendererTest {
    private final MessageFormatter fmt = new MessageFormatter(new MessagesConfig(), Logger.getAnonymousLogger());
    private final MessageRenderer renderer = new MessageRenderer(fmt, new KittySnapConfig.ChatForward(),
            id -> id == 42 ? "小猫" : null, id -> id == 7 ? new OriginalMessage("Alice", "123456789") : null);

    private Component render(String segments) {
        var message = new OB11Message();
        message.setSegments(OB11Message.getOB11Segments(JSON.parseArray(segments)));
        return renderer.render(message);
    }

    @Test
    void textAndFileNamesAreLiteralAndSegmentsStayInOrder() {
        var component = render("""
                [{"type":"text","data":{"text":"<red>猫"}},
                 {"type":"face","data":{"id":0}},
                 {"type":"at","data":{"qq":"42"}},
                 {"type":"at","data":{"qq":"13"}},
                 {"type":"file","data":{"file":"<blue>x.txt"}},
                 {"type":"unknown","data":{}}]
                """);
        assertEquals("<red>猫[惊讶]@小猫@13[文件 <blue>x.txt][其它消息]", fmt.plainText(component));
    }

    @Test
    void repliesUseSummaryAndOmitSpaceForEmptyBody() {
        assertEquals("[回复 Alice: 123456...] 好", fmt.plainText(render("""
                [{"type":"reply","data":{"id":7}},{"type":"text","data":{"text":"好"}}]
                """)));
        assertEquals("[回复 未知消息]", fmt.plainText(render("""
                [{"type":"reply","data":{"id":9}}]
                """)));
    }

    @Test
    void forwardLimitsNestedContentAndRetainsHover() {
        var component = render("""
                [{"type":"forward","data":{"id":"a","content":[
                   {"sender":{"nickname":"猫"},"message":[
                     {"type":"image","data":{"url":"https://example.org/cat.png"}},
                     {"type":"forward","data":{"id":"b"}}]}
                ]}}]
                """);
        assertEquals("[转发消息]", fmt.plainText(component));
        var hover = component.children().getFirst().hoverEvent();
        assertNotNull(hover);
        assertEquals("猫: [图片][转发消息]", fmt.plainText((Component) hover.value()));
    }

    @Test
    void imageKeepsClickActionAndTextOnBothSides() {
        var component = render("""
                [{"type":"text","data":{"text":"a"}},
                 {"type":"image","data":{"url":"https://example.org/cat.png"}},
                 {"type":"text","data":{"text":"b"}}]
                """);
        assertEquals("a[图片]b", fmt.plainText(component));
        assertNotNull(component.children().get(1).clickEvent());
    }
}
