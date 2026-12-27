package org.icarus.kittysnap.command;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.icarus.kittysnap.KittySnap;
import org.icarus.kittysnap.config.ConfigurationManager;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.exception.ArgumentParseException;
import org.incendo.cloud.exception.InvalidSyntaxException;
import org.incendo.cloud.exception.NoPermissionException;
import org.incendo.cloud.exception.NoSuchCommandException;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.paper.PaperCommandManager;
import org.incendo.cloud.parser.standard.LongParser;
import org.incendo.cloud.suggestion.SuggestionProvider;

import java.util.List;

import static org.icarus.kittysnap.message.Placeholders.of;
import static org.incendo.cloud.parser.standard.LongParser.longParser;
import static org.incendo.cloud.parser.standard.StringParser.greedyStringParser;

@SuppressWarnings("UnstableApiUsage")
public final class KittySnapCommand {
    private static final List<String> SUBCOMMANDS = List.of(
            "addgroup", "delgroup", "reconnect", "send", "debug", "reload");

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

        manager.command(root.handler(this::help));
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
        registerErrors(manager);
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

    private void help(CommandContext<CommandSourceStack> ctx) {
        var sender = sender(ctx);
        var fmt = cfg.formatter();
        String label = ctx.rawInput().peekString();
        sender.sendMessage(fmt.prefixed("command.usage-header"));
        for (String sub : SUBCOMMANDS) {
            sender.sendMessage(fmt.prefixed("command.usage-line", of("label", label, "subcommand", sub,
                    "description", fmt.raw("command." + sub + "-desc"))));
        }
        sender.sendMessage(fmt.prefixed("command.usage-footer"));
    }

    private void registerErrors(CommandManager<CommandSourceStack> manager) {
        var errors = manager.exceptionController();
        errors.registerHandler(NoPermissionException.class, error ->
                sender(error.context()).sendMessage(cfg.formatter().prefixed("command.no-permission")));
        errors.registerHandler(NoSuchCommandException.class, error -> {
            sender(error.context()).sendMessage(cfg.formatter().prefixed("command.unknown-subcommand",
                    of("subcommand", error.exception().suppliedCommand())));
            help(error.context());
        });
        errors.registerHandler(InvalidSyntaxException.class, error -> {
            var chain = error.exception().currentChain();
            String sub = chain.size() > 1 ? chain.get(1).name() : "";
            switch (sub) {
                case "addgroup", "delgroup", "send" ->
                        sender(error.context()).sendMessage(cfg.formatter().prefixed("command." + sub + "-usage"));
                default -> help(error.context());
            }
        });
        errors.registerHandler(ArgumentParseException.class, error -> {
            if (error.exception().getCause() instanceof LongParser.LongParseException invalid) {
                sender(error.context()).sendMessage(cfg.formatter().prefixed("internal.invalid-group-id",
                        of("input", invalid.input())));
            } else {
                help(error.context());
            }
        });
    }

    private static CommandSender sender(CommandContext<CommandSourceStack> ctx) {
        return ctx.sender().getSender();
    }
}
