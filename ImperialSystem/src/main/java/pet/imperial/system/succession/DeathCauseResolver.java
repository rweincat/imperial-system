package pet.imperial.system.succession;

import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.projectiles.ProjectileSource;

import java.util.UUID;

public class DeathCauseResolver {

    public record Resolution(
            boolean killedByPlayer,
            UUID killerPlayerUuid,
            String killerPlayerName,
            String causeDescription
    ) {
    }

    public Resolution resolve(PlayerDeathEvent event) {
        Player victim = event.getEntity();

        // 1. Primary: Player#getKiller()
        Player directKiller = victim.getKiller();
        if (directKiller != null && !directKiller.getUniqueId().equals(victim.getUniqueId())) {
            return new Resolution(
                    true,
                    directKiller.getUniqueId(),
                    directKiller.getName(),
                    directKiller.getName() + "와의 전투 중 붕어"
            );
        }

        // 2. Modern Paper DamageSource inspection (covers projectiles, indirect player attacks)
        DamageSource source = event.getDamageSource();
        if (source != null) {
            Entity causing = source.getCausingEntity();
            Player causingPlayer = extractPlayerAttacker(causing);
            if (causingPlayer != null && !causingPlayer.getUniqueId().equals(victim.getUniqueId())) {
                return new Resolution(
                        true,
                        causingPlayer.getUniqueId(),
                        causingPlayer.getName(),
                        causingPlayer.getName() + "와의 전투 중 붕어"
                );
            }
            Entity direct = source.getDirectEntity();
            Player directPlayer = extractPlayerAttacker(direct);
            if (directPlayer != null && !directPlayer.getUniqueId().equals(victim.getUniqueId())) {
                return new Resolution(
                        true,
                        directPlayer.getUniqueId(),
                        directPlayer.getName(),
                        directPlayer.getName() + "와의 전투 중 붕어"
                );
            }
            DamageType damageType = source.getDamageType();
            if (damageType == DamageType.HOT_FLOOR || damageType == DamageType.CAMPFIRE) {
                return new Resolution(false, null, null, "화염의 재앙");
            }
        }

        // 3. Fallback: last damage event
        EntityDamageEvent lastDamage = victim.getLastDamageCause();
        if (lastDamage instanceof EntityDamageByEntityEvent byEntity) {
            Player damagerPlayer = extractPlayerAttacker(byEntity.getDamager());
            if (damagerPlayer != null && !damagerPlayer.getUniqueId().equals(victim.getUniqueId())) {
                return new Resolution(
                        true,
                        damagerPlayer.getUniqueId(),
                        damagerPlayer.getName(),
                        damagerPlayer.getName() + "와의 전투 중 붕어"
                );
            }
            Entity damager = byEntity.getDamager();
            if (damager instanceof LivingEntity || damager instanceof Projectile) {
                return new Resolution(false, null, null, "야수 또는 적대적 생명체의 습격");
            }
        }

        if (lastDamage == null) {
            return new Resolution(false, null, null, "불의의 사고");
        }

        String label = switch (lastDamage.getCause()) {
            case FALL -> "불의의 추락 사고";
            case LAVA, FIRE, FIRE_TICK -> "화염의 재앙";
            case DROWNING -> "수난";
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> "폭발 사고";
            case VOID -> "공허의 재앙";
            case STARVATION -> "기력 쇠진";
            case MAGIC, POISON, WITHER, DRAGON_BREATH, SONIC_BOOM -> "마법 및 사술의 피해";
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, PROJECTILE -> "야수 또는 적대적 생명체의 습격";
            case SUFFOCATION, CRAMMING -> "질식 사고";
            case LIGHTNING -> "낙뢰 사고";
            case FREEZE -> "동상 사고";
            case FLY_INTO_WALL -> "충돌 사고";
            case THORNS -> "반격 피해";
            case FALLING_BLOCK -> "낙하물 사고";
            default -> "불의의 사고";
        };

        return new Resolution(false, null, null, label);
    }

    private Player extractPlayerAttacker(Entity entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof Player player) {
            return player;
        }
        if (entity instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
        }
        if (entity instanceof Tameable tameable && tameable.getOwner() instanceof Player owner) {
            return owner;
        }
        return null;
    }
}
