package org.maboroshi.partyanimals.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.maboroshi.partyanimals.PartyAnimals;
import org.maboroshi.partyanimals.config.ConfigManager;
import org.maboroshi.partyanimals.config.settings.MessageConfig;
import org.maboroshi.partyanimals.hook.VotifierHook;
import org.maboroshi.partyanimals.hook.migration.PinataPartyMigration;
import org.maboroshi.partyanimals.util.MessageUtils;

public class VoteCommand {
    private final PartyAnimals plugin;
    private final ConfigManager config;
    private final MessageUtils messageUtils;

    public VoteCommand(PartyAnimals plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfiguration();
        this.messageUtils = plugin.getMessageUtils();
    }

    public void attachTo(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("vote")
                .then(Commands.literal("check")
                        .requires(src -> src.getSender().hasPermission("partyanimals.vote"))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(this::suggestPlayers)
                                .executes(ctx -> {
                                    onCheck(ctx.getSource(), StringArgumentType.getString(ctx, "player"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(buildModifyNode("add", "partyanimals.vote.add"))
                .then(buildModifyNode("remove", "partyanimals.vote.remove"))
                .then(buildModifyNode("set", "partyanimals.vote.set"))
                .then(Commands.literal("migrate")
                        .requires(src -> src.getSender().hasPermission("partyanimals.vote.migrate"))
                        .then(Commands.literal("PinataParty").executes(ctx -> {
                            onMigrate(ctx.getSource());
                            return Command.SINGLE_SUCCESS;
                        })))
                .then(Commands.literal("send")
                        .requires(src -> src.getSender().hasPermission("partyanimals.vote.send"))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(this::suggestPlayers)
                                .executes(ctx -> {
                                    onSend(ctx.getSource(), StringArgumentType.getString(ctx, "player"), null);
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("service", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            onSend(
                                                    ctx.getSource(),
                                                    StringArgumentType.getString(ctx, "player"),
                                                    StringArgumentType.getString(ctx, "service"));
                                            return Command.SINGLE_SUCCESS;
                                        })))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildModifyNode(String action, String permission) {
        return Commands.literal(action)
                .requires(src -> src.getSender().hasPermission(permission))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(this::suggestPlayers)
                        .then(Commands.argument("amount", IntegerArgumentType.integer())
                                .executes(ctx -> {
                                    handleModify(
                                            ctx.getSource().getSender(),
                                            StringArgumentType.getString(ctx, "player"),
                                            IntegerArgumentType.getInteger(ctx, "amount"),
                                            action);
                                    return Command.SINGLE_SUCCESS;
                                })));
    }

    private CompletableFuture<Suggestions> suggestPlayers(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase().startsWith(remaining)) {
                builder.suggest(player.getName());
            }
        }
        return builder.buildFuture();
    }

    public void onCheck(CommandSourceStack source, String targetName) {
        CommandSender sender = source.getSender();
        MessageConfig msgConfig = config.getMessageConfig();

        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            UUID uuid = plugin.getDatabaseManager().getPlayerUUID(targetName);
            int votes = plugin.getDatabaseManager().getVotes(uuid);
            messageUtils.send(
                    sender,
                    msgConfig.vote.check,
                    messageUtils.tag("player", targetName),
                    messageUtils.tag("votes", String.valueOf(votes)));
        });
    }

    public void onMigrate(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        MessageConfig msgConfig = config.getMessageConfig();

        messageUtils.send(sender, msgConfig.vote.migrateStart);
        new PinataPartyMigration(plugin).migrate();
        messageUtils.send(sender, msgConfig.vote.migrateFinish);
    }

    public void onSend(CommandSourceStack source, String targetName, String service) {
        MessageConfig msgConfig = config.getMessageConfig();

        if (!Bukkit.getPluginManager().isPluginEnabled("Votifier")) {
            messageUtils.send(source.getSender(), msgConfig.vote.votifierDisabled);
            return;
        }

        String serviceName = (service != null && !service.isBlank()) ? service : "FakeService";
        VotifierHook.sendVote(source.getSender(), targetName, serviceName, messageUtils);
    }

    private void handleModify(CommandSender sender, String targetName, int amount, String action) {
        MessageConfig msgConfig = config.getMessageConfig();

        Bukkit.getAsyncScheduler().runNow(plugin, task -> {
            UUID uuid = plugin.getDatabaseManager().getPlayerUUID(targetName);
            int currentVotes = plugin.getDatabaseManager().getVotes(uuid);
            int finalChange = 0;

            if (action.equals("add")) {
                finalChange = amount;
            } else if (action.equals("remove")) {
                finalChange = -amount;
            } else if (action.equals("set")) {
                finalChange = amount - currentVotes;
            }

            if (finalChange == 0) {
                messageUtils.send(
                        sender,
                        msgConfig.vote.noChange,
                        messageUtils.tag("player", targetName),
                        messageUtils.tag("votes", String.valueOf(currentVotes)));
                return;
            }

            plugin.getDatabaseManager().addVote(uuid, targetName, "Admin", finalChange);
            int newTotal = currentVotes + finalChange;

            messageUtils.send(sender, msgConfig.vote.updateSuccess, messageUtils.tag("player", targetName));
            messageUtils.send(
                    sender,
                    msgConfig.vote.updateDetail,
                    messageUtils.tag("old_votes", String.valueOf(currentVotes)),
                    messageUtils.tag("new_votes", String.valueOf(newTotal)));
        });
    }
}
