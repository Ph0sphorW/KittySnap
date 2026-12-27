package org.icarus.kittysnap.bridge;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MessageBatcherTest {
    @Test
    void staleTimerDoesNotFlushNextBatchAndCloseFlushesOnlyOnce() {
        List<Runnable> timers = new ArrayList<>();
        List<List<String>> batches = new ArrayList<>();
        var batcher = new MessageBatcher(2, task -> {
            timers.add(task);
            return () -> {};
        }, batches::add);

        batcher.add("a");
        batcher.add("b");
        batcher.add("c");
        timers.getFirst().run();
        assertEquals(List.of(List.of("a", "b")), batches);
        timers.get(1).run();
        assertEquals(List.of(List.of("a", "b"), List.of("c")), batches);
        batcher.add("d");
        batcher.close();
        timers.getLast().run();
        batcher.close();
        assertEquals(List.of(List.of("a", "b"), List.of("c"), List.of("d")), batches);
    }
}
