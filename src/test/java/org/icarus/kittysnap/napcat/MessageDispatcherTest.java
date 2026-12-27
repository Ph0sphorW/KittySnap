package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSON;
import org.icarus.kittysnap.bridge.GroupRegistry;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.database.DatabaseManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MessageDispatcherTest {
    @TempDir Path directory;
    private ConfigurationManager cfg;
    private GroupRegistry groups;
    private DatabaseManager db;
    private MessageDispatcher dispatcher;
    private final List<String> broadcasts = new ArrayList<>();
    private final List<Long> lookups = new ArrayList<>();

    @BeforeEach
    void setUp() {
        cfg = new ConfigurationManager(directory, Logger.getAnonymousLogger());
        cfg.getConfig().database.jdbcUrl = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL";
        groups = new GroupRegistry(cfg);
        db = new DatabaseManager(cfg);
        assertTrue(db.reload());
        dispatcher = new MessageDispatcher(cfg, groups, db, (group, user) -> {
            lookups.add(user);
            return CompletableFuture.completedFuture("猫");
        }, (message, component) -> broadcasts.add(cfg.formatter().plainText(component)));
    }

    @AfterEach
    void close() {
        if (db != null) db.shutdown();
    }

    private void emit(String type) {
        var event = JSON.parseObject("""
                {"post_type":"%s","message_type":"group","group_id":12,"user_id":5,
                 "message_id":11,"sender":{"nickname":"Bob"},"message_format":"array",
                 "raw_message":"raw","message":[{"type":"at","data":{"qq":"42"}},
                 {"type":"at","data":{"qq":"42"}}]}
                """.formatted(type));
        dispatcher.dispatch(event, event.toJSONString());
    }

    @Test
    void slashSurvivesBothOneBotMessageFormats() {
        groups.add(12);
        var event = JSON.parseObject("""
                {"post_type":"message","message_type":"group","group_id":12,"user_id":5,
                 "message_id":11,"message_format":"array","raw_message":"/",
                 "message":[{"type":"text","data":{"text":"/"}}]}
                """);
        dispatcher.dispatch(event, event.toJSONString());
        event.put("message_id", 12);
        event.put("message_format", "string");
        event.put("message", "/");
        dispatcher.dispatch(event, event.toJSONString());
        assertEquals(List.of("/", "/"), broadcasts);
    }

    @Test
    void skipsUnmonitoredGroupBeforeQueries() {
        emit("message");
        assertTrue(lookups.isEmpty());
        assertTrue(broadcasts.isEmpty());
        assertNull(db.queryOriginalMessage(12, 11));
    }

    @Test
    void ownMessageSavedAsRenderedTextWithoutEcho() {
        emit("message_sent");
        assertEquals(List.of(42L), lookups);
        assertTrue(broadcasts.isEmpty());
        assertEquals("@猫@猫", db.queryOriginalMessage(12, 11).rawMessage());
    }

    @Test
    void groupEditsPersistAndDoNotDuplicateBroadcasts() {
        assertTrue(groups.add(12));
        assertFalse(groups.add(12));
        cfg.reload();
        groups.reload();
        assertTrue(db.reload());
        emit("message");
        assertEquals("raw", db.queryOriginalMessage(12, 11).rawMessage());
        assertTrue(groups.remove(12));
        cfg.reload();
        groups.reload();
        emit("message");
        assertEquals(List.of("@猫@猫"), broadcasts);
        assertEquals(List.of(42L), lookups);
    }

    @Test
    void changedDatabaseUsesNewTable() {
        groups.add(12);
        emit("message");
        cfg.reload();
        cfg.getConfig().database.tableName = "new_history";
        assertTrue(db.reload());
        assertNull(db.queryOriginalMessage(12, 11));
        emit("message");
        assertNotNull(db.queryOriginalMessage(12, 11));
    }

    @Test
    void invalidReplacementKeepsPreviousPoolUsable() {
        groups.add(12);
        emit("message");
        cfg.reload();
        cfg.getConfig().database.driverClass = "missing.Driver";
        assertFalse(db.reload());
        assertEquals("raw", db.queryOriginalMessage(12, 11).rawMessage());
    }
}
