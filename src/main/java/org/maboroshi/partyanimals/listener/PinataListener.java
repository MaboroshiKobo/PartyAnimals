package org.maboroshi.partyanimals.listener;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.maboroshi.partyanimals.PartyAnimals;
import org.maboroshi.partyanimals.api.event.pinata.PinataDeathEvent;
import org.maboroshi.partyanimals.api.event.pinata.PinataHitEvent;
import org.maboroshi.partyanimals.config.ConfigManager;
import org.maboroshi.partyanimals.config.settings.PinataConfig.ItemWhitelist;
import org.maboroshi.partyanimals.config.settings.PinataConfig.PinataConfiguration;
import org.maboroshi.partyanimals.handler.ActionHandler;
import org.maboroshi.partyanimals.handler.EffectHandler;
import org.maboroshi.partyanimals.handler.HitCooldownHandler;
import org.maboroshi.partyanimals.handler.ReflexHandler;
import org.maboroshi.partyanimals.manager.BossBarManager;
import org.maboroshi.partyanimals.manager.PinataManager;
import org.maboroshi.partyanimals.util.Log;
import org.maboroshi.partyanimals.util.MessageUtils;
import org.maboroshi.partyanimals.util.NamespacedKeys;

public class PinataListener implements Listener {
    private final PartyAnimals plugin;
    private final ConfigManager config;
    private final MessageUtils messageUtils;
    private final PinataManager pinataManager;
    private final BossBarManager bossBarManager;
    private final HitCooldownHandler hitCooldownHandler;
    private final EffectHandler effectHandler;
    private final ActionHandler actionHandler;
    private final ReflexHandler reflexHandler;

    public PinataListener(PartyAnimals plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfiguration();
        this.messageUtils = plugin.getMessageUtils();
        this.pinataManager = plugin.getPinataManager();
        this.bossBarManager = plugin.getBossBarManager();
        this.hitCooldownHandler = pinataManager.getHitCooldownHandler();
        this.effectHandler = plugin.getEffectHandler();
        this.actionHandler = plugin.getActionHandler();
        this.reflexHandler = pinataManager.getReflexHandler();
    }

    @EventHandler
    public void onPinataLoad(EntityAddToWorldEvent event) {
        if (!(event.getEntity() instanceof LivingEntity pinata)) return;
        if (!pinataManager.isPinata(pinata)) return;

        pinata.getScheduler()
                .run(
                        plugin,
                        (task) -> {
                            if (pinata.isValid()) {
                                Log.debug("Restoring pinata state: " + pinata.getUniqueId());
                                pinataManager.activatePinata(pinata);
                            }
                        },
                        null);
    }

    @EventHandler
    public void onDismount(EntityDismountEvent event) {
        if (event.getEntity() instanceof LivingEntity livingEntity && pinataManager.isPinataPassenger(livingEntity)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPinataInteract(PlayerInteractEntityEvent event) {
        if (event.getRightClicked() instanceof LivingEntity livingEntity) {
            if (pinataManager.isPinata(livingEntity) || pinataManager.isPinataPassenger(livingEntity)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onPinataInteractAt(PlayerInteractAtEntityEvent event) {
        if (event.getRightClicked() instanceof LivingEntity livingEntity) {
            if (pinataManager.isPinata(livingEntity) || pinataManager.isPinataPassenger(livingEntity)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPinataHit(EntityDamageByEntityEvent event) {
        if (plugin.getPinataManager() == null) return;

        LivingEntity pinata;
        if (event.getEntity() instanceof LivingEntity livingEntity) {
            if (pinataManager.isPinata(livingEntity)) {
                pinata = livingEntity;
            } else if (pinataManager.isPinataPassenger(livingEntity)) {
                pinata = pinataManager.getPinataVehicle(livingEntity);
            } else {
                return;
            }
        } else {
            return;
        }

        if (pinata == null || !pinata.isValid()) return;

        if (!(event.getDamager() instanceof Player player)) {
            Log.debug("Non-player entity attempted to damage pinata: " + pinata);
            event.setCancelled(true);
            return;
        }

        PinataConfiguration pinataConfig = pinataManager.getPinataConfig(pinata);

        if (!checkPermission(player, pinataConfig)) {
            Log.debug("Player " + player.getName() + " does not have permission to hit pinatas.");
            event.setCancelled(true);
            return;
        }

        if (!isItemAllowed(player, pinataConfig.interaction.allowedItems)) {
            Log.debug("Player " + player.getName() + " attempted to hit pinata " + pinata + " with disallowed item.");
            event.setCancelled(true);
            return;
        }

        if (hitCooldownHandler.isOnCooldown(player, pinata)) {
            Log.debug("Player " + player.getName() + " attempted to hit pinata " + pinata + " but is on cooldown.");
            event.setCancelled(true);
            return;
        }

        hitCooldownHandler.applyCooldown(player, pinata);

        reflexHandler.onDamage(pinata, player, pinataConfig);

        var hitEvent = new PinataHitEvent(pinata, player);
        plugin.getServer().getPluginManager().callEvent(hitEvent);

        if (hitEvent.isCancelled()) {
            return;
        }

        event.setCancelled(true);

        int currentHits = pinata.getPersistentDataContainer()
                .getOrDefault(NamespacedKeys.PINATA_HEALTH, PersistentDataType.INTEGER, 1);
        currentHits--;

        Log.debug("Pinata "
                + pinata
                + " (UUID: "
                + pinata.getUniqueId()
                + ") hit by player "
                + player.getName()
                + ". Remaining hits: "
                + currentHits);

        if (currentHits <= 0) {
            handlePinataDeath(pinata, player, pinataConfig);
        } else {
            pinata.getPersistentDataContainer()
                    .set(NamespacedKeys.PINATA_HEALTH, PersistentDataType.INTEGER, currentHits);
            effectHandler.playEffects(pinataConfig.events.hit.effects, pinata.getLocation(), false);

            if (pinataConfig.appearance.damageFlash) {
                pinata.playHurtAnimation(0);
                if (pinata.getPassengers() != null) {
                    for (org.bukkit.entity.Entity passenger : pinata.getPassengers()) {
                        if (passenger instanceof LivingEntity livingPassenger) {
                            livingPassenger.playHurtAnimation(0);
                        }
                    }
                }
            }

            Log.debug("Processing hit commands for player: " + player.getName());
            actionHandler.process(player, pinataConfig.events.hit.actions.values(), cmd -> plugin.getMessageUtils()
                    .parsePinataPlaceholders(pinata, cmd));

            String hitMessage = config.getMessageConfig().pinata.gameplay.hitSuccess;
            if (hitMessage != null && !hitMessage.isEmpty()) messageUtils.send(player, hitMessage);

            int actualMaxHealth = pinata.getPersistentDataContainer()
                    .getOrDefault(NamespacedKeys.PINATA_MAX_HEALTH, PersistentDataType.INTEGER, currentHits);

            bossBarManager.updatePinataBossBar(
                    pinata, currentHits, actualMaxHealth, NamespacedKeys.PINATA_SPAWN_TIME, pinataConfig);
        }
    }

    @EventHandler
    public void onPinataDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity livingEntity)) return;

        LivingEntity pinata;
        if (pinataManager.isPinata(livingEntity)) {
            pinata = livingEntity;
        } else if (pinataManager.isPinataPassenger(livingEntity)) {
            event.setCancelled(true);
            return;
        } else {
            return;
        }

        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
            PinataConfiguration pinataConfig = pinataManager.getPinataConfig(pinata);

            if (pinataConfig == null || !pinataConfig.behavior.voidProtection.enabled) {
                return;
            }

            if ("KILL".equalsIgnoreCase(pinataConfig.behavior.voidProtection.action)) {
                event.setCancelled(false);
            } else {
                event.setCancelled(true);
                Location spawnLoc = pinataManager.getSpawnLocation(pinata);
                if (spawnLoc == null) {
                    Log.warn("Could not find saved spawn location for pinata " + pinata.getUniqueId());
                    return;
                }
                pinata.teleportAsync(spawnLoc).thenAccept(success -> {
                    if (success) {
                        pinata.setVelocity(new Vector(0, 0, 0));
                    }
                });
            }
            return;
        }

        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != EntityDamageEvent.DamageCause.PROJECTILE) {
            Log.debug("Pinata "
                    + pinata
                    + " (UUID: "
                    + pinata.getUniqueId()
                    + ") attempted to take non-player damage: "
                    + event.getCause());
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        bossBarManager.handleJoin(event.getPlayer());
    }

    private boolean checkPermission(Player player, PinataConfiguration pinataConfig) {
        String permission = pinataConfig.interaction.permission;
        if (permission == null || permission.isEmpty()) return true;
        if (!player.hasPermission(permission)) {
            String noPermission = config.getMessageConfig().pinata.gameplay.hitNoPermission;
            if (noPermission != null && !noPermission.isEmpty()) {
                messageUtils.send(player, noPermission);
            }
            return false;
        }
        return true;
    }

    private boolean isItemAllowed(Player player, ItemWhitelist allowedItems) {
        if (!allowedItems.enabled || allowedItems.materialNames == null || allowedItems.materialNames.isEmpty()) {
            return true;
        }

        Material heldMaterial = player.getInventory().getItemInMainHand().getType();
        ItemType heldItem = heldMaterial.asItemType();
        boolean isAllowed = false;

        var itemRegistry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ITEM);
        for (String configName : allowedItems.materialNames) {
            NamespacedKey key = NamespacedKey.fromString(configName.toLowerCase(Locale.ROOT));
            ItemType targetItem = key != null ? itemRegistry.get(key) : null;
            if (targetItem == null) {
                Log.warn("Invalid item type '" + configName + "' in allowed-items config.");
                continue;
            }
            if (targetItem.equals(heldItem)) {
                isAllowed = true;
                break;
            }
        }

        if (!isAllowed) {
            String allowedItemsMessage = config.getMessageConfig().pinata.gameplay.hitWrongItem;
            if (allowedItemsMessage != null && !allowedItemsMessage.isEmpty()) {
                messageUtils.send(player, allowedItemsMessage, messageUtils.tag("item", heldMaterial.name()));
            }
            return false;
        }

        return true;
    }

    private void handlePinataDeath(LivingEntity pinata, Player player, PinataConfiguration pinataConfig) {
        Log.debug("Handling pinata death for pinata: "
                + pinata
                + " (UUID: "
                + pinata.getUniqueId()
                + ") by player: "
                + player.getName());

        var event = new PinataDeathEvent(pinata, player);
        plugin.getServer().getPluginManager().callEvent(event);

        effectHandler.playEffects(pinataConfig.events.death.effects, pinata.getLocation(), false);

        Log.debug("Processing last hit commands...");
        actionHandler.process(player, pinataConfig.events.lastHit.actions.values(), cmd -> plugin.getMessageUtils()
                .parsePinataPlaceholders(pinata, cmd));

        String lastHitMessage = config.getMessageConfig().pinata.gameplay.lastHit;
        messageUtils.send(player, lastHitMessage, messageUtils.tag("player", player.getName()));

        Log.debug("Processing death commands...");
        actionHandler.process(player, pinataConfig.events.death.actions.values(), cmd -> plugin.getMessageUtils()
                .parsePinataPlaceholders(pinata, cmd));

        String downedMessage = config.getMessageConfig().pinata.events.defeated;
        messageUtils.send(plugin.getServer(), downedMessage, messageUtils.tag("player", player.getName()));

        pinataManager.safelyRemovePinata(pinata);
    }
}
