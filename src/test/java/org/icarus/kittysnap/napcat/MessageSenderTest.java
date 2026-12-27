package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.icarus.kittysnap.config.MessagesConfig;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.message.MessageLogger;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MessageSenderTest {
    private final Logger logger = Logger.getAnonymousLogger();
    private final MessageSender sender = new MessageSender(new MessageLogger(logger,
            () -> new MessageFormatter(new MessagesConfig(), logger)));
    private final List<JSONObject> sent = new ArrayList<>();
    private final List<CompletableFuture<WebSocket>> writes = new ArrayList<>();
    private final WebSocket socket = (WebSocket) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{WebSocket.class}, (proxy, method, args) -> {
                assertEquals("sendText", method.getName());
                sent.add(JSON.parseObject(args[0].toString()));
                var write = new CompletableFuture<WebSocket>();
                writes.add(write);
                return write;
            });

    @Test
    void offlineQueueAndNewWritesShareOneSerialStream() {
        sender.sendGroupMessage(12, "a");
        sender.sendGroupMessage(12, "b");
        assertTrue(sent.isEmpty());
        sender.connected(socket);
        sender.sendGroupMessage(12, "c");
        assertEquals(1, sent.size());
        writes.getFirst().complete(socket);
        assertEquals(2, sent.size());
        writes.get(1).complete(socket);
        assertEquals(List.of("a", "b", "c"), sent.stream()
                .map(json -> json.getJSONObject("params").getString("message")).toList());
    }

    @Test
    void cachesByGroupAndMemberAndClearsPendingLookupsOnDisconnect() {
        sender.connected(socket);
        var name = sender.memberName(1, 42);
        assertSame(name, sender.memberName(1, 42));
        writes.getFirst().complete(socket);
        assertTrue(sender.routeEcho(JSONObject.of("echo", sent.getFirst().getString("echo"),
                "data", JSONObject.of("card", "群名片", "nickname", "昵称"))));
        assertEquals("群名片", name.join());
        assertSame(name, sender.memberName(1, 42));

        var other = sender.memberName(2, 42);
        assertEquals(2, sent.size());
        sender.disconnected();
        assertNull(other.join());
        sender.connected(socket);
        assertNotSame(name, sender.memberName(1, 42));
        assertEquals(3, sent.size());
    }
}
