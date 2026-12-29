package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSONObject;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.icarus.kittysnap.config.ConfigurationManager;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import static org.icarus.kittysnap.message.Placeholders.of;

public final class NapcatWebSocketClient {
    private final JavaPlugin plugin;
    private final ConfigurationManager cfg;
    private final HttpClient http = HttpClient.newHttpClient();
    private final MessageSender sender;
    private final ExecutorService inbound;
    private BiConsumer<JSONObject, String> dispatch;
    private WebSocket socket;
    private NapcatListener listener;
    private BukkitTask retry;

    public NapcatWebSocketClient(JavaPlugin plugin, ConfigurationManager cfg) {
        this.plugin = plugin;
        this.cfg = cfg;
        this.sender = new MessageSender(cfg.log(), () -> {
            var options = cfg.getConfig().getNapcat();
            return new MessageSender.QueueSettings(
                    options.getMaxOfflineMessages(),
                    TimeUnit.SECONDS.toNanos(options.getOfflineMessageTtlSeconds()),
                    TimeUnit.MILLISECONDS.toNanos(options.getReplayIntervalMs()));
        });
        this.inbound = Executors.newSingleThreadExecutor(task ->
                Thread.ofPlatform().daemon().name(cfg.getConfig().getNapcat().getThreadName()).unstarted(task));
    }

    public synchronized void connect(BiConsumer<JSONObject, String> dispatch) {
        this.dispatch = dispatch;
        if (listener == null) doConnect();
    }

    public synchronized boolean isConnected() {
        return socket != null;
    }

    public synchronized void reconnect() {
        closeConnection(cfg.getConfig().getNapcat().getManualReconnectReason());
        inbound.execute(() -> Thread.currentThread().setName(cfg.getConfig().getNapcat().getThreadName()));
        doConnect();
    }

    public synchronized void disconnect() {
        closeConnection(cfg.getConfig().getNapcat().getCloseReason());
        sender.close();
        inbound.shutdownNow();
        http.shutdown();
    }

    private void closeConnection(String reason) {
        listener = null;
        if (retry != null) {
            retry.cancel();
            retry = null;
        }
        var drained = sender.disconnected();
        if (socket != null) {
            WebSocket old = socket;
            socket = null;
            int code = cfg.getConfig().getNapcat().getCloseCode();
            drained.handle((ignored, error) -> null)
                    .thenCompose(ignored -> old.sendClose(code, reason))
                    .orTimeout(3, TimeUnit.SECONDS)
                    .exceptionally(error -> {
                        old.abort();
                        return null;
                    });
        }
    }

    private void doConnect() {
        var options = cfg.getConfig().getNapcat();
        var attempt = new NapcatListener(this, cfg);
        listener = attempt;
        try {
            cfg.log().fine("websocket.connecting", of("url", options.getWsUrl()));
            var builder = http.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(options.getConnectTimeout()));
            if (!options.getToken().isEmpty()) builder.header("Authorization", "Bearer " + options.getToken());
            builder.buildAsync(URI.create(options.getWsUrl()), attempt)
                    .exceptionally(error -> {
                        closed(attempt, error);
                        return null;
                    });
        } catch (RuntimeException error) {
            closed(attempt, error);
        }
    }

    synchronized void opened(NapcatListener source, WebSocket ws) {
        if (source != listener) {
            ws.abort();
            return;
        }
        socket = ws;
        sender.connected(ws);
        cfg.log().fine("websocket.connected", of("url", cfg.getConfig().getNapcat().getWsUrl()));
        ws.request(1);
    }

    synchronized void received(NapcatListener source, JSONObject event, String raw) {
        if (source != listener || sender.routeEcho(event)) return;
        plugin.getLogger().fine(() -> {
            int max = cfg.getConfig().getNapcat().getDebugTruncateLength();
            return "[WS-RECV] <- " + (raw.length() > max ? raw.substring(0, max) + "..." : raw);
        });
        inbound.execute(() -> dispatch.accept(event, raw));
    }

    synchronized void closed(NapcatListener source, Throwable error) {
        if (source != listener) return;
        if (error != null) {
            cfg.log().warning(socket == null ? "websocket.connect-failed" : "websocket.error",
                    error, of("message", error.getMessage()));
        }
        socket = null;
        sender.disconnected();
        if (!plugin.isEnabled() || retry != null) return;
        int delay = cfg.getConfig().getNapcat().getReconnectDelay();
        cfg.log().fine("websocket.reconnecting", of("delay", delay));
        retry = plugin.getServer().getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            synchronized (this) {
                if (listener != source) return;
                retry = null;
                doConnect();
            }
        }, delay * 20L);
    }

    public void sendGroupMessage(long groupId, String message) {
        sender.sendGroupMessage(groupId, message);
    }

    public CompletableFuture<JSONObject> sendAction(String action, JSONObject params, long timeoutMs) {
        return sender.sendAction(action, params, timeoutMs);
    }

    public CompletableFuture<String> memberName(long groupId, long userId) {
        return sender.memberName(groupId, userId);
    }
}
