package org.maboroshi.partyanimals.handler;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.maboroshi.partyanimals.config.objects.effects.EffectGroup;
import org.maboroshi.partyanimals.config.objects.effects.ParticleEffect;
import org.maboroshi.partyanimals.config.objects.effects.SoundEffect;
import org.maboroshi.partyanimals.util.Log;

public class EffectHandler {
    public void playEffects(EffectGroup group, Location location, boolean globalSound) {
        if (group == null) return;

        if (group.sounds != null && !group.sounds.isEmpty()) {
            for (SoundEffect sound : group.sounds.values()) {
                playSound(sound, location, globalSound);
            }
        }

        if (location == null || location.getWorld() == null) return;

        if (group.particles != null && !group.particles.isEmpty()) {
            for (ParticleEffect particle : group.particles.values()) {
                playParticle(particle, location);
            }
        }
    }

    private void playSound(SoundEffect sound, Location location, boolean globalSound) {
        if (sound.type == null || sound.type.isEmpty()) return;

        try {
            if (globalSound) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.playSound(p.getLocation(), sound.type, sound.volume, sound.pitch);
                }
            } else {
                if (location != null && location.getWorld() != null) {
                    location.getWorld().playSound(location, sound.type, sound.volume, sound.pitch);
                }
            }
        } catch (Exception e) {
            Log.debug("Failed to play sound: " + sound.type);
        }
    }

    private void playParticle(ParticleEffect particleData, Location location) {
        String particleType = particleData.type;
        if (particleType == null || particleType.isEmpty()) return;

        NamespacedKey particleKey = NamespacedKey.fromString(particleType.toLowerCase(Locale.ROOT));
        Particle particle = particleKey != null
                ? RegistryAccess.registryAccess().getRegistry(RegistryKey.PARTICLE_TYPE).get(particleKey)
                : null;
        if (particle == null) {
            Log.error("Invalid particle type in config: " + particleType);
            return;
        }

        double speed = particleData.speed;
        double offX = 0.5;
        double offY = 0.5;
        double offZ = 0.5;

        if (particleData.offset != null) {
            offX = particleData.offset.x;
            offY = particleData.offset.y;
            offZ = particleData.offset.z;
        }

        location.getWorld()
                .spawnParticle(
                        particle, location.clone().add(0, 1.0, 0), particleData.count, offX, offY, offZ, speed);
    }
}
