package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSONObject;
import org.icarus.kittysnap.message.MessageLogger;

import java.net.http.WebSocket;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static org.icarus.kittysnap.message.Placeholders.of;

/**
 * 同一个 WebSocket 上所有写操作串行执行，断线消息进入队列，重连后限速补发。
 */
final class MessageSender {
    record QueueSettings(int capacity, long ttlNanos, long replayIntervalNanos) {
        QueueSettings {
            if (capacity < 0 || ttlNanos <= 0 || replayIntervalNanos < 0) {
                throw new IllegalArgumentException("Invalid offline message queue settings");
            }
        }

        static QueueSettings defaults() {
            return new QueueSettings(200, TimeUnit.SECONDS.toNanos(300), TimeUnit.MILLISECONDS.toNanos(100));
        }
    }

    @FunctionalInterface
    interface Scheduler {
        void schedule(Runnable task, long delayNanos);
    }

    private record Member(long groupId, long userId) {
    }

    private record Lookup(CompletableFuture<String> name, long expiresAt) {
    }

    private record Queued(PendingMessage message, long enqueuedAt) {
    }

    private final MessageLogger log;
    private final Supplier<QueueSettings> settings;
    private final LongSupplier clock;
    private final Scheduler scheduler;
    private final Deque<Queued> pending = new ArrayDeque<>();
    private final Map<String, CompletableFuture<JSONObject>> calls = new ConcurrentHashMap<>();
    private final LinkedHashMap<Member, Lookup> members = new LinkedHashMap<>();
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    private WebSocket socket;
    private long generation;
    private long previousTtl = Long.MAX_VALUE;
    private boolean replayScheduled;
    private boolean closed;

    MessageSender(MessageLogger log) {
        this(log, QueueSettings::defaults, System::nanoTime, MessageSender::scheduleDefault);
    }

    MessageSender(MessageLogger log, Supplier<QueueSettings> settings) {
        this(log, settings, System::nanoTime, MessageSender::scheduleDefault);
    }

    MessageSender(MessageLogger log, Supplier<QueueSettings> settings, LongSupplier clock, Scheduler scheduler) {
        this.log = log;
        this.settings = settings;
        this.clock = clock;
        this.scheduler = scheduler;
    }

    private static void scheduleDefault(Runnable task, long delayNanos) {
        CompletableFuture.delayedExecutor(delayNanos, TimeUnit.NANOSECONDS).execute(task);
    }

    synchronized void connected(WebSocket socket) {
        if (closed) return;
        this.socket = socket;
        writes = CompletableFuture.completedFuture(null);
        generation++;
        replayScheduled = !pending.isEmpty();
        if (replayScheduled) sendNextQueued(socket, generation);
    }

    synchronized CompletableFuture<Void> disconnected() {
        socket = null;
        generation++;
        replayScheduled = false;
        members.clear();
        calls.values().forEach(f -> f.complete(null));
        calls.clear();
        if (!closed) prune(clock.getAsLong(), settings.get());
        return writes;
    }

    synchronized void close() {
        if (closed) return;
        closed = true;
        socket = null;
        generation++;
        replayScheduled = false;
        pending.clear();
        members.clear();
        calls.values().forEach(f -> f.complete(null));
        calls.clear();
    }

    synchronized void sendGroupMessage(long groupId, String message) {
        if (closed) return;
        var next = new PendingMessage(groupId, message);
        if (socket != null && !replayScheduled) {
            sendNow(socket, next);
            return;
        }

        var current = settings.get();
        long now = clock.getAsLong();
        prune(now, current);
        if (current.capacity() == 0) {
            if (socket != null) sendNow(socket, next);
            return;
        }
        if (pending.size() == current.capacity()) pending.removeFirst();
        pending.addLast(new Queued(next, now));
    }

    private void prune(long now, QueueSettings current) {
        // Entries are ordered by enqueue time. A longer TTL must not revive expired messages.
        long ttl = Math.min(previousTtl, current.ttlNanos());
        previousTtl = current.ttlNanos();
        while (!pending.isEmpty() && (pending.size() > current.capacity()
                || now - pending.getFirst().enqueuedAt() >= ttl)) {
            pending.removeFirst();
        }
    }

    /**
     * Called while holding the monitor, only for the current connection generation.
     */
    private void sendNextQueued(WebSocket target, long currentGeneration) {
        if (closed || socket != target || generation != currentGeneration) return;
        prune(clock.getAsLong(), settings.get());
        if (pending.isEmpty()) {
            replayScheduled = false;
            return;
        }
        // An action may occupy the socket while the replay timer is running. Keep the
        // message in the queue until it can actually be handed to this connection.
        if (!writes.isDone()) {
            writes.whenComplete((ignored, error) -> replayNext(target, currentGeneration));
            return;
        }
        PendingMessage next = pending.removeFirst().message();
        writeGroupMessage(target, next).whenComplete((ignored, error) -> {
            if (error != null) {
                log.warning("websocket.send-failed", of("group_id", next.groupId(), "message", error.getMessage()));
            }
            synchronized (this) {
                if (closed || socket != target || generation != currentGeneration) return;
                if (pending.isEmpty()) {
                    replayScheduled = false;
                    return;
                }
                scheduler.schedule(() -> replayNext(target, currentGeneration),
                        settings.get().replayIntervalNanos());
            }
        });
    }

    private void replayNext(WebSocket target, long expectedGeneration) {
        synchronized (this) {
            if (closed || socket != target || generation != expectedGeneration || !replayScheduled) return;
            sendNextQueued(target, expectedGeneration);
        }
    }

    private void sendNow(WebSocket target, PendingMessage message) {
        writeGroupMessage(target, message).exceptionally(error -> {
            log.warning("websocket.send-failed", of("group_id", message.groupId(), "message", error.getMessage()));
            return null;
        });
    }

    private CompletableFuture<Void> writeGroupMessage(WebSocket target, PendingMessage message) {
        var params = JSONObject.of("group_id", message.groupId(), "message", message.message());
        return write(target, JSONObject.of("action", "send_group_msg", "params", params));
    }

    private CompletableFuture<Void> write(WebSocket target, JSONObject payload) {
        writes = writes.handle((ignored, error) -> null)
                .thenCompose(ignored -> target.sendText(payload.toJSONString(), true))
                .thenAccept(ignored -> {
                });
        return writes;
    }

    boolean routeEcho(JSONObject response) {
        String echo = response.getString("echo");
        if (echo == null || echo.isEmpty()) return false;
        var call = calls.remove(echo);
        if (call != null) call.complete(response);
        return true;
    }

    synchronized CompletableFuture<JSONObject> sendAction(String action, JSONObject params, long timeoutMs) {
        WebSocket target = socket;
        if (target == null) return CompletableFuture.completedFuture(null);
        String echo = UUID.randomUUID().toString();
        var response = new CompletableFuture<JSONObject>();
        calls.put(echo, response);
        write(target, JSONObject.of("action", action, "params", params, "echo", echo))
                .exceptionally(error -> {
                    response.complete(null);
                    return null;
                });
        return response.completeOnTimeout(null, timeoutMs, TimeUnit.MILLISECONDS)
                .whenComplete((value, error) -> calls.remove(echo));
    }

    synchronized CompletableFuture<String> memberName(long groupId, long userId) {
        var member = new Member(groupId, userId);
        long now = System.nanoTime();
        Lookup cached = members.get(member);
        if (cached != null && now - cached.expiresAt() < 0
                && (!cached.name().isDone() || cached.name().getNow(null) != null)) {
            return cached.name();
        }
        var params = JSONObject.of("group_id", groupId, "user_id", userId);
        var name = sendAction("get_group_member_info", params, 3000)
                .thenApply(MessageSender::displayName).exceptionally(error -> null);
        members.put(member, new Lookup(name, now + TimeUnit.MINUTES.toNanos(1)));
        if (members.size() > 1024) members.pollFirstEntry();
        return name;
    }

    private static String displayName(JSONObject response) {
        var data = response == null ? null : response.getJSONObject("data");
        if (data == null) return null;
        String card = data.getString("card");
        return card != null && !card.isEmpty() ? card : data.getString("nickname");
    }
}
