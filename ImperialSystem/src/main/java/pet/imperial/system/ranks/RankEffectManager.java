package pet.imperial.system.ranks;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import pet.imperial.system.ImperialSystem;
import pet.imperial.system.config.ConfigManager;
import pet.imperial.system.config.ConfigManager.EffectSpec;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class RankEffectManager {

    private final ImperialSystem plugin;
    private final ConfigManager configManager;

    public RankEffectManager(ImperialSystem plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
    }

    public void applyRankEffects(UUID uuid, Rank rank) {
        runOnMainThread(() -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                applyRankEffects(player, rank);
            }
        });
    }

    public void applyRankEffects(Player player, Rank rank) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> applyRankEffects(player, rank));
            return;
        }
        List<EffectSpec> specs = configManager.getRankEffects(rank);

        // Remove only managed infinite effects that are no longer part of this rank
        Set<PotionEffectType> managedTypes = collectManagedTypes();
        for (PotionEffectType type : managedTypes) {
            PotionEffect existing = player.getPotionEffect(type);
            if (existing == null || !existing.isInfinite()) {
                continue;
            }
            boolean keepSame = false;
            for (EffectSpec spec : specs) {
                if (spec.type().equals(type) && existing.getAmplifier() == spec.amplifier()) {
                    keepSame = true;
                    break;
                }
            }
            if (!keepSame) {
                player.removePotionEffect(type);
            }
        }

        for (EffectSpec spec : specs) {
            PotionEffect existing = player.getPotionEffect(spec.type());
            if (existing != null && existing.isInfinite() && existing.getAmplifier() == spec.amplifier()) {
                continue;
            }
            PotionEffect effect = new PotionEffect(
                    spec.type(),
                    PotionEffect.INFINITE_DURATION,
                    spec.amplifier(),
                    true,
                    false,
                    true
            );
            player.addPotionEffect(effect);
        }
    }

    public void clearManagedEffects(Player player) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> clearManagedEffects(player));
            return;
        }
        Set<PotionEffectType> managedTypes = collectManagedTypes();
        for (PotionEffectType type : managedTypes) {
            PotionEffect existing = player.getPotionEffect(type);
            if (existing != null && existing.isInfinite()) {
                player.removePotionEffect(type);
            }
        }
    }

    private Set<PotionEffectType> collectManagedTypes() {
        Set<PotionEffectType> types = new HashSet<>();
        for (Rank rank : Rank.values()) {
            for (EffectSpec spec : configManager.getRankEffects(rank)) {
                types.add(spec.type());
            }
        }
        return types;
    }

    private void runOnMainThread(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
}
