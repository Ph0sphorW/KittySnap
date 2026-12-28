package org.icarus.kittysnap.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.icarus.kittysnap.KittySnap;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.minecraft.extras.MinecraftHelp;
import org.incendo.cloud.paper.PaperCommandManager;
import org.incendo.cloud.suggestion.SuggestionProvider;

import static org.icarus.kittysnap.message.Placeholders.of;
import static org.incendo.cloud.parser.standard.LongParser.longParser;
import static org.incendo.cloud.parser.standard.StringParser.greedyStringParser;

@SuppressWarnings("UnstableApiUsage")
public final class KittySnapCommand {
    private final KittySnap plugin;
    private final ConfigurationManager cfg;

    public KittySnapCommand(KittySnap plugin, ConfigurationManager cfg) {
        this.plugin = plugin;
        this.cfg = cfg;
    }

    public void register() {
        register(PaperCommandManager.builder()
                .executionCoordinator(ExecutionCoordinator.simpleCoordinator())
                .buildOnEnable(plugin));
    }

    void register(CommandManager<CommandSourceStack> manager) {
        var root = manager.commandBuilder("kittysnap", "ks", "bot").permission("kittysnap.admin");
        SuggestionProvider<CommandSourceStack> groups = SuggestionProvider.blockingStrings((ctx, input) ->
                plugin.getGroupRegistry().groups().stream()
                        .map(String::valueOf)
                        .filter(id -> id.startsWith(input.remainingInput()))
                        .sorted()
                        .toList());

        var help = MinecraftHelp.<CommandSourceStack>builder()
                .commandManager(manager)
                .audienceProvider(CommandSourceStack::getSender)
                .commandPrefix("/kittysnap help")
                .maxResultsPerPage(10)
                .build();
        manager.command(root.handler(ctx -> help.queryCommands("", ctx.sender())));
        manager.command(root.literal("help")
                .optional("query", greedyStringParser())
                .handler(ctx -> help.queryCommands(ctx.getOrDefault("query", ""), ctx.sender())));
        manager.command(root.literal("addgroup")
                .required("group_id", longParser(1L))
                .handler(ctx -> {
                    long id = ctx.get("group_id");
                    boolean added = plugin.getGroupRegistry().add(id);
                    reply(ctx, added ? "command.addgroup-done" : "internal.addgroup-already-exists", id);
                }));
        manager.command(root.literal("delgroup")
                .required("group_id", longParser(1L), groups)
                .handler(ctx -> {
                    long id = ctx.get("group_id");
                    boolean removed = plugin.getGroupRegistry().remove(id);
                    reply(ctx, removed ? "command.delgroup-done" : "command.delgroup-not-found", id);
                }));
        manager.command(root.literal("send")
                .required("group_id", longParser(1L), groups)
                .required("text", greedyStringParser())
                .handler(this::send));
        manager.command(root.literal("reconnect").handler(ctx -> {
            sender(ctx).sendMessage(cfg.formatter().prefixed("command.reconnect-done"));
            plugin.getNapcatClient().reconnect();
        }));
        manager.command(root.literal("debug").handler(ctx -> {
            boolean enabled = !plugin.isDebugMode();
            plugin.setDebugMode(enabled);
            sender(ctx).sendMessage(cfg.formatter().prefixed(
                    enabled ? "command.debug-toggled-on" : "command.debug-toggled-off"));
        }));
        manager.command(root.literal("reload").handler(ctx -> {
            boolean ready = plugin.reload();
            sender(ctx).sendMessage(cfg.formatter().prefixed(
                    ready ? "command.reload-done" : "database.pool-init-failed"));
        }));
    }

    private void send(CommandContext<CommandSourceStack> ctx) {
        long id = ctx.get("group_id");
        if (!plugin.getGroupRegistry().groups().contains(id)) {
            reply(ctx, "command.send-not-monitored", id);
            return;
        }
        plugin.getNapcatClient().sendGroupMessage(id, ctx.get("text"));
        reply(ctx, "command.send-done", id);
    }

    private void reply(CommandContext<CommandSourceStack> ctx, String key, long groupId) {
        sender(ctx).sendMessage(cfg.formatter().prefixed(key, of("group_id", groupId)));
    }

    private static CommandSender sender(CommandContext<CommandSourceStack> ctx) {
        return ctx.sender().getSender();
    }
}
