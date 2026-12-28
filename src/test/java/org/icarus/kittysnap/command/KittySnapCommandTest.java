package org.icarus.kittysnap.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import org.bukkit.command.CommandSender;
import org.icarus.kittysnap.KittySnap;
import org.icarus.kittysnap.bridge.GroupRegistry;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.icarus.kittysnap.napcat.NapcatWebSocketClient;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KittySnapCommandTest {
    private final KittySnap plugin = mock(KittySnap.class);
    private final NapcatWebSocketClient client = mock(NapcatWebSocketClient.class);
    private final CommandSourceStack source = mock(CommandSourceStack.class);
    private final CommandSender sender = mock(CommandSender.class);
    private ConfigurationManager cfg;
    private boolean admin = true;
    private final CommandManager<CommandSourceStack> manager = new CommandManager<>(
            ExecutionCoordinator.simpleCoordinator(), CommandRegistrationHandler.nullCommandRegistrationHandler()) {
        @Override
        public boolean hasPermission(CommandSourceStack sender, String permission) {
            return admin && permission.equals("kittysnap.admin");
        }
    };

    @BeforeEach
    void register(@TempDir Path directory) {
        cfg = new ConfigurationManager(directory, Logger.getAnonymousLogger());
        // Cloud 的详情页会直接发送组件构造器，沿用 Audience 的默认转换。
        doCallRealMethod().when(sender).sendMessage(any(ComponentLike.class));
        when(source.getSender()).thenReturn(sender);
        when(plugin.getGroupRegistry()).thenReturn(new GroupRegistry(cfg));
        when(plugin.getNapcatClient()).thenReturn(client);
        new KittySnapCommand(plugin, cfg).register(manager);
    }

    private void execute(String input) {
        manager.commandExecutor().executeCommand(source, input).join();
    }

    @Test
    void aliasesAndGroupCommandsPreserveLongIdsAndMessageText() {
        execute("ks addgroup 3333333333");
        execute("bot send 3333333333 /hello world <white>");
        verify(client).sendGroupMessage(3333333333L, "/hello world <white>");
        execute("kittysnap delgroup 3333333333");
        execute("ks send 3333333333 ignored");
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectsInvalidInputAndMissingPermission() {
        assertThrows(CompletionException.class, () -> execute("ks addgroup 0"));
        assertTrue(plugin.getGroupRegistry().groups().isEmpty());
        admin = false;
        assertThrows(CompletionException.class, () -> execute("ks addgroup 7"));
        assertTrue(plugin.getGroupRegistry().groups().isEmpty());
    }

    @Test
    void cloudRendersRegisteredCommandsWithoutLegacyTemplates() {
        execute("ks");
        String help = output();
        for (String sub : List.of("addgroup", "delgroup", "send", "reconnect", "debug", "reload")) {
            assertTrue(help.contains("kittysnap " + sub), help);
        }
        assertTrue(help.contains("send <group_id> <text>"), help);
        assertFalse(help.contains("%s"));
        assertFalse(help.contains("<missing"));
    }

    @Test
    void helpQueryShowsCommandDetailsAndMissingArgumentsNeverSend() {
        execute("bot help kittysnap send");
        String details = output();
        assertTrue(details.contains("group_id") && details.contains("text"), details);
        assertThrows(CompletionException.class, () -> execute("ks send 7"));
        verifyNoInteractions(client);
    }

    private String output() {
        var lines = ArgumentCaptor.forClass(Component.class);
        verify(sender, atLeastOnce()).sendMessage(lines.capture());
        return lines.getAllValues().stream().map(cfg.formatter()::plainText).collect(Collectors.joining("\n"));
    }

    @Test
    void suggestsOnlyMatchingMonitoredGroups() {
        execute("ks addgroup 1234");
        execute("ks addgroup 9876");
        for (String command : List.of("ks send 12", "bot delgroup 12")) {
            var ids = manager.suggestionFactory().suggestImmediately(source, command).list().stream()
                    .map(suggestion -> suggestion.suggestion()).toList();
            assertEquals(List.of("1234"), ids);
        }
    }

    @Test
    void lifecycleCommandsDispatchOnce() {
        execute("ks debug");
        execute("ks reconnect");
        execute("ks reload");
        verify(plugin).setDebugMode(true);
        verify(client).reconnect();
        verify(plugin).reload();
    }
}
