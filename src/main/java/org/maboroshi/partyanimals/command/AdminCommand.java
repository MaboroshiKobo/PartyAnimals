package org.maboroshi.partyanimals.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.maboroshi.partyanimals.PartyAnimals;
import org.maboroshi.partyanimals.config.ConfigManager;
import org.maboroshi.partyanimals.config.settings.MessageConfig;
import org.maboroshi.partyanimals.util.Log;
import org.maboroshi.partyanimals.util.MessageUtils;

public class AdminCommand {
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private final PartyAnimals plugin;
    private final ConfigManager config;
    private final MessageUtils messageUtils;

    public AdminCommand(PartyAnimals plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfiguration();
        this.messageUtils = plugin.getMessageUtils();
    }

    public void attachTo(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.executes(ctx -> {
                    onAbout(ctx.getSource());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("about").executes(ctx -> {
                    onAbout(ctx.getSource());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("version").executes(ctx -> {
                    onAbout(ctx.getSource());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("reload")
                        .requires(src -> src.getSender().hasPermission("partyanimals.reload"))
                        .executes(ctx -> {
                            onReload(ctx.getSource());
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("help").executes(ctx -> {
                    onHelp(ctx.getSource());
                    return Command.SINGLE_SUCCESS;
                }));
    }

    public void onAbout(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        MessageConfig msgConfig = config.getMessageConfig();

        String version = plugin.getPluginMeta().getVersion();
        String authors = String.join(", ", plugin.getPluginMeta().getAuthors());

        TagResolver placeholders = TagResolver.resolver(
                Placeholder.parsed("prefix", msgConfig.prefix),
                Placeholder.parsed("version", version),
                Placeholder.parsed("authors", authors));

        sender.sendMessage(MINI_MESSAGE.deserialize(msgConfig.commands.about, placeholders));
    }

    public void onReload(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        MessageConfig msgConfig = config.getMessageConfig();

        if (plugin.reload()) {
            Log.info("Configuration reloaded by " + sender.getName());
            messageUtils.send(sender, msgConfig.commands.reloadSuccess);
        } else {
            Log.warn("Failed to reload configuration by " + sender.getName());
            messageUtils.send(sender, msgConfig.commands.reloadFail);
        }
    }

    public void onHelp(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        MessageConfig msgConfig = config.getMessageConfig();

        messageUtils.send(sender, msgConfig.help.header);

        sendHelpLine(sender, "partyanimals reload", msgConfig.help.reload, "partyanimals.reload");
        sendHelpLine(
                sender,
                "partyanimals pinata start [template] [location]",
                msgConfig.help.pinataStart,
                "partyanimals.pinata.start");
        sendHelpLine(
                sender,
                "partyanimals pinata spawn [template] [location]",
                msgConfig.help.pinataSpawn,
                "partyanimals.pinata.spawn");
        sendHelpLine(
                sender, "partyanimals pinata killall", msgConfig.help.pinataKillall, "partyanimals.pinata.killall");
        sendHelpLine(
                sender,
                "partyanimals pinata spawnpoint add <name>",
                msgConfig.help.spawnPointAdd,
                "partyanimals.pinata.spawnpoint.add");
        sendHelpLine(
                sender,
                "partyanimals pinata spawnpoint remove <name>",
                msgConfig.help.spawnPointRemove,
                "partyanimals.pinata.spawnpoint.remove");

        sendHelpLine(sender, "partyanimals vote check <player>", msgConfig.help.voteCheck, "partyanimals.vote");
        sendHelpLine(sender, "partyanimals vote <add|remove|set>", msgConfig.help.voteModify, "partyanimals.vote.add");
        sendHelpLine(
                sender, "partyanimals vote send <player> [service]", msgConfig.help.voteSend, "partyanimals.vote.send");
        sendHelpLine(
                sender, "partyanimals vote migrate <plugin>", msgConfig.help.voteMigrate, "partyanimals.vote.migrate");
    }

    private void sendHelpLine(CommandSender sender, String command, String description, String permission) {
        if (permission != null && !sender.hasPermission(permission)) {
            return;
        }
        String format = config.getMessageConfig().help.entry;
        messageUtils.send(
                sender, format, messageUtils.tag("command", command), messageUtils.tag("description", description));
    }
}
