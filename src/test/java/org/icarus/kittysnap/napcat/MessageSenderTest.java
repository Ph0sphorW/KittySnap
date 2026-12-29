package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.icarus.kittysnap.config.MessagesConfig;
import org.icarus.kittysnap.message.MessageFormatter;
import org.icarus.kittysnap.message.MessageLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.http.WebSocket;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MessageSenderTest {
    private record Scheduled(Runnable task, long delayNanos) {}

    private final Logger logger = Logger.getAnonymousLogger();
    private final MessageLogger log = new MessageLogger(logger,
            () -> new MessageFormatter(new MessagesConfig(), logger));
    private final List<JSONObject> sent = new ArrayList<>();
    private final List<CompletableFuture<WebSocket>> writes = new ArrayList<>();
    private final Deque<Scheduled> scheduled = new ArrayDeque<>();
    private final WebSocket socket = (WebSocket) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{WebSocket.class}, (proxy, method, args) -> {
                assertEquals("sendText", method.getName());
                sent.add(JSON.parseObject(args[0].toString()));
                var write = new CompletableFuture<WebSocket>();
                writes.add(write);
                return write;
            });
    private long now;
    private MessageSender sender;

    @BeforeEach
    void setUp() {
        sender = newSender(200, 300, 0);
    }

    @Test
    void offlineQueueAndNewWritesShareOneSerialStream() {
        sender.sendGroupMessage(12, "a");
        sender.sendGroupMessage(12, "b");
        assertTrue(sent.isEmpty());
        sender.connected(socket);
        sender.sendGroupMessage(12, "c");
        assertEquals(List.of("a"), messages());
        writes.getFirst().complete(socket);
        runNextScheduled();
        assertEquals(List.of("a", "b"), messages());
        writes.get(1).complete(socket);
        runNextScheduled();
        assertEquals(List.of("a", "b", "c"), messages());
        writes.get(2).complete(socket);
        assertTrue(scheduled.isEmpty());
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

    @Test
    void offlineQueueDropsOldestMessagesAtConfiguredCapacity() {
        sender = newSender(2, 60, 0);
        for (String message : List.of("a", "b", "c")) {
            sender.sendGroupMessage(1, message);
        }
        sender.connected(socket);
        assertEquals(List.of("b"), messages());
        writes.getFirst().complete(socket);
        runNextScheduled();
        assertEquals(List.of("b", "c"), messages());
        writes.get(1).complete(socket);
        assertTrue(scheduled.isEmpty());
    }

    @Test
    void zeroCapacityDisablesOfflineQueueButAllowsLiveSends() {
        sender = newSender(0, 60, 100);
        sender.sendGroupMessage(1, "dropped");
        sender.connected(socket);
        assertTrue(sent.isEmpty());
        sender.sendGroupMessage(1, "live");
        assertEquals(List.of("live"), messages());
    }

    @Test
    void expiredMessagesAreCleanedOnEnqueueAndConnect() {
        sender = newSender(10, 10, 0);
        sender.sendGroupMessage(1, "old");
        now = TimeUnit.SECONDS.toNanos(11);
        sender.sendGroupMessage(1, "fresh");
        sender.connected(socket);
        assertEquals(List.of("fresh"), messages());
        writes.getFirst().complete(socket);
        assertTrue(scheduled.isEmpty());
    }

    @Test
    void expiredMessagesArePrunedDuringReplay() {
        sender = newSender(10, 10, 0);
        sender.sendGroupMessage(1, "first");
        sender.sendGroupMessage(1, "second");
        sender.connected(socket);
        assertEquals(List.of("first"), messages());
        now = TimeUnit.SECONDS.toNanos(11);
        writes.getFirst().complete(socket);
        runNextScheduled();
        assertEquals(List.of("first"), messages());
        assertTrue(scheduled.isEmpty());
    }

    @Test
    void reconnectReplayIsPacedAndLiveMessagesStayInOrder() {
        sender = newSender(10, 60, 250);
        sender.sendGroupMessage(1, "a");
        sender.sendGroupMessage(1, "b");
        sender.connected(socket);
        assertEquals(List.of("a"), messages());
        writes.getFirst().complete(socket);
        assertEquals(1, scheduled.size());
        assertEquals(TimeUnit.MILLISECONDS.toNanos(250), scheduled.getFirst().delayNanos());

        sender.sendGroupMessage(1, "c");
        sender.sendGroupMessage(1, "d");
        assertEquals(1, scheduled.size());
        runNextScheduled();
        assertEquals(List.of("a", "b"), messages());
        writes.get(1).complete(socket);
        assertEquals(1, scheduled.size());
        runNextScheduled();
        assertEquals(List.of("a", "b", "c"), messages());
        writes.get(2).complete(socket);
        assertEquals(1, scheduled.size());
        runNextScheduled();
        assertEquals(List.of("a", "b", "c", "d"), messages());
        writes.get(3).complete(socket);
        assertTrue(scheduled.isEmpty());
    }

    @Test
    void reconnectCancelsStaleReplayAndResumesQueue() {
        sender = newSender(10, 60, 1000);
        sender.sendGroupMessage(1, "a");
        sender.sendGroupMessage(1, "b");
        sender.sendGroupMessage(1, "c");
        sender.connected(socket);
        assertEquals(List.of("a"), messages());
        writes.getFirst().complete(socket);
        assertEquals(1, scheduled.size());
        sender.disconnected();
        sender.sendGroupMessage(1, "d");
        runNextScheduled();
        assertEquals(List.of("a"), messages());
        assertTrue(scheduled.isEmpty());

        sender.connected(socket);
        assertEquals(List.of("a", "b"), messages());
        writes.get(1).complete(socket);
        runNextScheduled();
        assertEquals(List.of("a", "b", "c"), messages());
        writes.get(2).complete(socket);
        runNextScheduled();
        assertEquals(List.of("a", "b", "c", "d"), messages());
        writes.get(3).complete(socket);
        assertTrue(scheduled.isEmpty());
    }

    @Test
    void staleInFlightCompletionCannotScheduleAfterReconnect() {
        sender = newSender(10, 60, 500);
        sender.sendGroupMessage(1, "a");
        sender.sendGroupMessage(1, "b");
        sender.connected(socket);
        assertEquals(List.of("a"), messages());
        sender.disconnected();
        sender.connected(socket);
        assertEquals(List.of("a", "b"), messages());
        writes.getFirst().complete(socket);
        assertTrue(scheduled.isEmpty());
        writes.get(1).complete(socket);
        assertTrue(scheduled.isEmpty());
        assertEquals(List.of("a", "b"), messages());
    }

    @Test
    void closeCancelsReplayAndDropsQueuedAndFutureMessages() {
        sender = newSender(10, 60, 500);
        sender.sendGroupMessage(1, "a");
        sender.sendGroupMessage(1, "b");
        sender.connected(socket);
        assertEquals(List.of("a"), messages());
        writes.getFirst().complete(socket);
        assertEquals(1, scheduled.size());

        sender.close();
        runNextScheduled();
        assertEquals(List.of("a"), messages());
        sender.sendGroupMessage(1, "c");
        sender.connected(socket);
        assertEquals(List.of("a"), messages());
        assertTrue(scheduled.isEmpty());
        assertNull(sender.sendAction("test", JSONObject.of(), 10).join());
    }

    @Test
    void replayBacklogStaysBoundedWhileNewMessagesArrive() {
        sender = newSender(2, 60, 100);
        sender.sendGroupMessage(1, "in flight");
        sender.sendGroupMessage(1, "old");
        sender.connected(socket);
        sender.sendGroupMessage(1, "newer");
        sender.sendGroupMessage(2, "newest");
        writes.getFirst().complete(socket);
        runNextScheduled();
        writes.get(1).complete(socket);
        runNextScheduled();
        assertEquals(List.of("in flight", "newer", "newest"), messages());
    }

    @Test
    void liveMessageDuringFinalReplayWriteStillWaitsForInterval() {
        sender = newSender(2, 60, 100);
        sender.sendGroupMessage(1, "offline");
        sender.connected(socket);
        sender.sendGroupMessage(1, "live");
        writes.getFirst().complete(socket);
        assertEquals(List.of("offline"), messages());
        assertEquals(TimeUnit.MILLISECONDS.toNanos(100), scheduled.getFirst().delayNanos());
        runNextScheduled();
        assertEquals(List.of("offline", "live"), messages());
    }

    @Test
    void replayWaitingBehindAnActionSurvivesAnotherDisconnect() {
        sender.sendGroupMessage(1, "a");
        sender.sendGroupMessage(1, "b");
        sender.connected(socket);
        writes.getFirst().complete(socket);
        sender.sendAction("test", JSONObject.of(), 3000);
        runNextScheduled();
        assertEquals(2, sent.size());
        sender.disconnected();
        sender.connected(socket);
        assertEquals(3, sent.size());
        assertEquals("b", sent.getLast().getJSONObject("params").getString("message"));
        writes.get(1).complete(socket);
        assertEquals(3, sent.size());
    }

    @Test
    void shorterTtlOnReloadAlsoAppliesToQueuedMessages() {
        var settings = new AtomicReference<>(new MessageSender.QueueSettings(
                3, TimeUnit.SECONDS.toNanos(60), 0));
        sender = new MessageSender(log, settings::get, () -> now,
                (task, delay) -> scheduled.addLast(new Scheduled(task, delay)));
        sender.sendGroupMessage(1, "stale");
        now = TimeUnit.SECONDS.toNanos(10);
        settings.set(new MessageSender.QueueSettings(3, now, 0));
        sender.connected(socket);
        assertTrue(sent.isEmpty());
    }

    @Test
    void queueSettingsAreReadOnEachOperation() {
        var settings = new AtomicReference<>(new MessageSender.QueueSettings(
                3, TimeUnit.SECONDS.toNanos(60), 0));
        sender = new MessageSender(log, settings::get, () -> now,
                (task, delayNanos) -> scheduled.addLast(new Scheduled(task, delayNanos)));
        sender.sendGroupMessage(1, "a");
        sender.sendGroupMessage(1, "b");
        settings.set(new MessageSender.QueueSettings(1, TimeUnit.SECONDS.toNanos(60), 0));
        sender.sendGroupMessage(1, "c");
        sender.connected(socket);
        assertEquals(List.of("c"), messages());
    }

    private MessageSender newSender(int capacity, int ttlSeconds, int intervalMs) {
        return new MessageSender(log,
                () -> new MessageSender.QueueSettings(capacity,
                        TimeUnit.SECONDS.toNanos(ttlSeconds),
                        TimeUnit.MILLISECONDS.toNanos(intervalMs)),
                () -> now,
                (task, delayNanos) -> scheduled.addLast(new Scheduled(task, delayNanos)));
    }

    private List<String> messages() {
        return sent.stream()
                .map(json -> json.getJSONObject("params").getString("message"))
                .toList();
    }

    private void runNextScheduled() {
        scheduled.removeFirst().task().run();
    }
}
