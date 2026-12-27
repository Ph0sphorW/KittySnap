package org.icarus.kittysnap.bridge;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 消息批处理器
 */
public final class MessageBatcher implements AutoCloseable {
    private final int limit;
    private final Function<Runnable, Runnable> schedule;
    private final Consumer<List<String>> send;
    private final List<String> batch = new ArrayList<>();
    private Runnable cancelTimer;
    private long generation;

    public MessageBatcher(JavaPlugin plugin, int maxBatchSize, int intervalSeconds, Consumer<List<String>> send) {
        this(maxBatchSize, task -> Bukkit.getScheduler()
                .runTaskLaterAsynchronously(plugin, task, Math.max(1, intervalSeconds) * 20L)::cancel, send);
    }

    MessageBatcher(int limit, Function<Runnable, Runnable> schedule, Consumer<List<String>> send) {
        this.limit = Math.max(1, limit);
        this.schedule = schedule;
        this.send = send;
    }

    public synchronized void add(String message) {
        batch.add(message);
        if (batch.size() >= limit) {
            flush();
        } else if (cancelTimer == null) {
            long current = ++generation;
            cancelTimer = schedule.apply(() -> onTimer(current));
        }
    }

    private synchronized void onTimer(long current) {
        // 取消前已开始执行的旧任务不能刷出新一批消息。
        if (current != generation) return;
        cancelTimer = null;
        flush();
    }

    public synchronized void flush() {
        generation++;
        if (cancelTimer != null) {
            cancelTimer.run();
            cancelTimer = null;
        }
        if (batch.isEmpty()) return;
        var messages = List.copyOf(batch);
        batch.clear();
        send.accept(messages);
    }

    @Override
    public void close() {
        flush();
    }
}
