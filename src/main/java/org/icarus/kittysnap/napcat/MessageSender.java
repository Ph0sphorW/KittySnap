package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSONObject;
import org.icarus.kittysnap.message.MessageLogger;

import java.net.http.WebSocket;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static org.icarus.kittysnap.message.Placeholders.of;

/** 同一个 WebSocket 上所有写操作串行执行，接收响应无需等待渲染线程。 */
final class MessageSender {
    private record Member(long groupId, long userId) {}
    private record Lookup(CompletableFuture<String> name, long expiresAt) {}

    private final MessageLogger log;
    private final Queue<PendingMessage> pending = new ArrayDeque<>();
    private final Map<String, CompletableFuture<JSONObject>> calls = new ConcurrentHashMap<>();
    private final LinkedHashMap<Member, Lookup> members = new LinkedHashMap<>();
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    private WebSocket socket;

    MessageSender(MessageLogger log) {
        this.log = log;
    }

    synchronized void connected(WebSocket socket) {
        this.socket = socket;
        writes = CompletableFuture.completedFuture(null);
        while (!pending.isEmpty()) {
            var next = pending.remove();
            sendGroupMessage(next.groupId(), next.message());
        }
    }

    synchronized CompletableFuture<Void> disconnected() {
        socket = null;
        members.clear();
        calls.values().forEach(f -> f.complete(null));
        calls.clear();
        return writes;
    }

    synchronized void sendGroupMessage(long groupId, String message) {
        if (socket == null) {
            pending.add(new PendingMessage(groupId, message));
            return;
        }
        var params = JSONObject.of("group_id", groupId, "message", message);
        write(JSONObject.of("action", "send_group_msg", "params", params))
                .exceptionally(error -> {
                    log.warning("websocket.send-failed", of("group_id", groupId, "message", error.getMessage()));
                    return null;
                });
    }

    private CompletableFuture<Void> write(JSONObject payload) {
        WebSocket target = socket;
        writes = writes.handle((ignored, error) -> null)
                .thenCompose(ignored -> target.sendText(payload.toJSONString(), true))
                .thenAccept(ignored -> {});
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
        if (socket == null) return CompletableFuture.completedFuture(null);
        String echo = UUID.randomUUID().toString();
        var response = new CompletableFuture<JSONObject>();
        calls.put(echo, response);
        write(JSONObject.of("action", action, "params", params, "echo", echo))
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
