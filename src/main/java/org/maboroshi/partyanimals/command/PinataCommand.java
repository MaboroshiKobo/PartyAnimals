package org.maboroshi.partyanimals.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.maboroshi.partyanimals.PartyAnimals;
import org.maboroshi.partyanimals.config.ConfigManager;
import org.maboroshi.partyanimals.config.objects.SerializableLocation;
import org.maboroshi.partyanimals.util.MessageUtils;

public class PinataCommand {
    private final PartyAnimals plugin;
    private final ConfigManager config;
    private final MessageUtils messageUtils;

    public PinataCommand(PartyAnimals plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfiguration();
        this.messageUtils = plugin.getMessageUtils();
    }

    public void attachTo(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("pinata")
                .then(buildStartOrSpawn("start", "partyanimals.pinata.start"))
                .then(buildStartOrSpawn("spawn", "partyanimals.pinata.spawn"))
                .then(Commands.literal("killall")
                        .requires(src -> src.getSender().hasPermission("partyanimals.pinata.killall"))
                        .executes(ctx -> {
                            onKillAll(ctx.getSource());
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("spawnpoint")
                        .then(Commands.literal("add")
                                .requires(src -> src.getSender().hasPermission("partyanimals.pinata.spawnpoint.add"))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> {
                                            onAddSpawnPoint(ctx.getSource(), StringArgumentType.getString(ctx, "name"));
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("remove")
                                .requires(src -> src.getSender().hasPermission("partyanimals.pinata.spawnpoint.remove"))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests(suggestSpawnPoints())
                                        .executes(ctx -> {
                                            onRemoveSpawnPoint(
                                                    ctx.getSource(), StringArgumentType.getString(ctx, "name"));
                                            return Command.SINGLE_SUCCESS;
                                        })))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildStartOrSpawn(String literal, String permission) {
        boolean isStart = literal.equals("start");
        return Commands.literal(literal)
                .requires(src -> src.getSender().hasPermission(permission))
                .executes(ctx -> runStartOrSpawn(ctx.getSource(), isStart, null, null, null))
                .then(Commands.argument("template", StringArgumentType.word())
                        .suggests(suggest(() -> config.getPinataConfigs().keySet()))
                        .executes(ctx -> runStartOrSpawn(
                                ctx.getSource(), isStart, StringArgumentType.getString(ctx, "template"), null, null))
                        .then(Commands.argument("location", StringArgumentType.word())
                                .suggests(suggestSpawnPoints())
                                .executes(ctx -> runStartOrSpawn(
                                        ctx.getSource(),
                                        isStart,
                                        StringArgumentType.getString(ctx, "template"),
                                        StringArgumentType.getString(ctx, "location"),
                                        null))
                                .then(Commands.argument("passenger", StringArgumentType.word())
                                        .suggests(suggestPlayers())
                                        .executes(ctx -> runStartOrSpawn(
                                                ctx.getSource(),
                                                isStart,
                                                StringArgumentType.getString(ctx, "template"),
                                                StringArgumentType.getString(ctx, "location"),
                                                StringArgumentType.getString(ctx, "passenger"))))));
    }

    private int runStartOrSpawn(
            CommandSourceStack source, boolean isStart, String template, String location, String passenger) {
        if (isStart) {
            onStart(source, template, location, passenger);
        } else {
            onSpawn(source, template, location, passenger);
        }
        return Command.SINGLE_SUCCESS;
    }

    private SuggestionProvider<CommandSourceStack> suggestSpawnPoints() {
        return suggest(() -> {
            var spawnPoints = config.getMainConfig().modules.pinata.spawnPoints;
            return spawnPoints != null ? spawnPoints.keySet() : List.of();
        });
    }

    private SuggestionProvider<CommandSourceStack> suggestPlayers() {
        return suggest(
                () -> Bukkit.getOnlinePlayers().stream().map(Player::getName).toList());
    }

    private SuggestionProvider<CommandSourceStack> suggest(Supplier<Collection<String>> supplier) {
        return (ctx, builder) -> {
            String remaining = builder.getRemainingLowerCase();
            Collection<String> values = supplier.get();
            if (values != null) {
                values.stream()
                        .filter(s -> s.toLowerCase().startsWith(remaining))
                        .forEach(builder::suggest);
            }
            return builder.buildFuture();
        };
    }

    public void onStart(CommandSourceStack source, String templateId, String locationName, String passengerProfile) {
        String selectedTemplate = (templateId != null && !templateId.isEmpty()) ? templateId : "default";
        Location location = resolveLocation(source, locationName, selectedTemplate, "start");
        if (location == null) return;

        plugin.getPinataManager().startCountdown(location, selectedTemplate, passengerProfile);

        messageUtils.send(
                source.getSender(),
                config.getMessageConfig().pinata.events.starting,
                messageUtils.tagParsed(
                        "location", location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ()));
    }

    public void onSpawn(CommandSourceStack source, String templateId, String locationName, String passengerProfile) {
        String selectedTemplate = (templateId != null && !templateId.isEmpty()) ? templateId : "default";
        Location location = resolveLocation(source, locationName, selectedTemplate, "spawn");
        if (location == null) return;

        plugin.getPinataManager().spawnPinata(location, selectedTemplate, passengerProfile);

        messageUtils.send(
                source.getSender(),
                config.getMessageConfig().pinata.events.spawned,
                messageUtils.tagParsed(
                        "location", location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ()));
    }

    public void onKillAll(CommandSourceStack source) {
        plugin.getPinataManager().cleanup();
        messageUtils.send(source.getSender(), "<prefix> <green>Killed all active pinatas.");
    }

    public void onAddSpawnPoint(CommandSourceStack source, String locationName) {
        if (!(source.getSender() instanceof Player player)) {
            messageUtils.send(source.getSender(), config.getMessageConfig().commands.playerOnly);
            return;
        }

        SerializableLocation spawnLocation = new SerializableLocation(player.getLocation());
        config.getMainConfig().modules.pinata.spawnPoints.put(locationName, spawnLocation);
        config.saveConfig();

        messageUtils.send(
                player,
                config.getMessageConfig().pinata.admin.spawnPointAdded,
                messageUtils.tag("location", locationName));
    }

    public void onRemoveSpawnPoint(CommandSourceStack source, String locationName) {
        SerializableLocation removed =
                config.getMainConfig().modules.pinata.spawnPoints.remove(locationName);

        if (removed != null) {
            config.saveConfig();
            messageUtils.send(
                    source.getSender(),
                    config.getMessageConfig().pinata.admin.spawnPointRemoved,
                    messageUtils.tag("location", locationName));
        } else {
            messageUtils.send(
                    source.getSender(),
                    config.getMessageConfig().pinata.admin.spawnPointUnknown,
                    messageUtils.tag("location", locationName));
        }
    }

    private Location resolveLocation(
            CommandSourceStack source, String locationName, String templateId, String commandContext) {
        if (locationName != null && !locationName.isEmpty()) {
            var pinataConfig = config.getPinataConfig(templateId);
            if (pinataConfig == null) {
                messageUtils.send(
                        source.getSender(),
                        config.getMessageConfig().pinata.admin.unknownTemplate,
                        messageUtils.tagParsed("template", templateId));
                return null;
            }
            SerializableLocation spawnLocation =
                    config.getMainConfig().modules.pinata.spawnPoints.get(locationName);
            if (spawnLocation == null) {
                messageUtils.send(
                        source.getSender(),
                        config.getMessageConfig().pinata.admin.spawnPointUnknown,
                        messageUtils.tag("location", locationName));
                return null;
            }
            return spawnLocation.toBukkit();
        }
        if (source.getSender() instanceof Player player) {
            return player.getLocation();
        }
        sendUsage(source.getSender(), "/partyanimals pinata " + commandContext + " [template] [location]");
        return null;
    }

    private void sendUsage(CommandSender sender, String usage) {
        messageUtils.send(sender, config.getMessageConfig().commands.usageHelp, messageUtils.tag("usage-help", usage));
    }
}
