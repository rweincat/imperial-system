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
import pet.imperial.system.i18n.I18n;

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
                    combatDeath(directKiller.getName())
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
                        combatDeath(causingPlayer.getName())
                );
            }
            Entity direct = source.getDirectEntity();
            Player directPlayer = extractPlayerAttacker(direct);
            if (directPlayer != null && !directPlayer.getUniqueId().equals(victim.getUniqueId())) {
                return new Resolution(
                        true,
                        directPlayer.getUniqueId(),
                        directPlayer.getName(),
                        combatDeath(directPlayer.getName())
                );
            }
            DamageType damageType = source.getDamageType();
            if (damageType == DamageType.HOT_FLOOR || damageType == DamageType.CAMPFIRE) {
                return new Resolution(false, null, null, I18n.text("Fire / Lava", "화염 / 용암"));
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
                        combatDeath(damagerPlayer.getName())
                );
            }
            Entity damager = byEntity.getDamager();
            if (damager instanceof LivingEntity || damager instanceof Projectile) {
                return new Resolution(false, null, null, I18n.text("Slain by mob", "몬스터 / 적대적 생명체 처치"));
            }
        }

        if (lastDamage == null) {
            return new Resolution(false, null, null, I18n.text("Accident", "불의의 사고"));
        }

        String label = switch (lastDamage.getCause()) {
            case FALL -> I18n.text("Fall damage", "추락사");
            case LAVA, FIRE, FIRE_TICK -> I18n.text("Fire / Lava", "화염 / 용암");
            case DROWNING -> I18n.text("Drowning", "익사");
            case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> I18n.text("Explosion", "폭발");
            case VOID -> I18n.text("Void", "공허");
            case STARVATION -> I18n.text("Starvation", "아사");
            case MAGIC, POISON, WITHER, DRAGON_BREATH, SONIC_BOOM -> I18n.text("Magic / Effect", "마법 / 상태이상");
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, PROJECTILE -> I18n.text("Slain by mob", "몬스터 / 적대적 생명체 처치");
            case SUFFOCATION, CRAMMING -> I18n.text("Suffocation", "질식");
            case LIGHTNING -> I18n.text("Lightning", "낙뢰");
            case FREEZE -> I18n.text("Freezing", "동사");
            case FLY_INTO_WALL -> I18n.text("Kinetic energy", "충돌사");
            case THORNS -> I18n.text("Thorns", "가시 반사");
            case FALLING_BLOCK -> I18n.text("Falling block", "낙하물");
            default -> I18n.text("Accident", "불의의 사고");
        };

        return new Resolution(false, null, null, label);
    }

    private String combatDeath(String killerName) {
        return I18n.text("Killed by " + killerName, killerName + "와의 전투 중 사망");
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
