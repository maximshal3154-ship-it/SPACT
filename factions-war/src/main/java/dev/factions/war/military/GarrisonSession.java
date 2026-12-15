package dev.factions.war.military;

import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.work.WorkSession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Garrison duty for militia (spec 17.3, 18): patrol near the faction storage,
 * advance on enemy storages while at war, and engage enemies in melee. Ordered
 * retreats from BattleManager pull the squad home. Vanilla villagers have no
 * attack goals, so hits land through Mob.doHurtTarget on a short cooldown.
 */
public class GarrisonSession implements WorkSession {

    private static final double PATROL_LEASH = 24.0;
    private static final double REACH = 3.0;
    private static final double SCAN_RANGE = 24.0;
    private static final double ADVANCE_HOLD = 8.0;
    private static final double ADVANCE_MAX = 128.0;
    private static final double RETREAT_HOLD = 16.0;
    private static final int ATTACK_COOLDOWN = 20;
    private static final float MELEE_FALLBACK_DAMAGE = 3.0F;

    private int attackCooldown;
    private boolean retreating;
    @Nullable
    private BlockPos post;
    @Nullable
    private BlockPos objective;
    @Nullable
    private LivingEntity enemy;

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        String ownFaction = dev.factions.war.member.MembershipAttachments.get(mob).factionId();
        retreating = BattleManager.isRetreating(mob.getUUID(), level.getGameTime());
        if (retreating) {
            enemy = null;
            objective = null;
            if (mob.getTarget() != null) {
                mob.setTarget(null);
            }
            retreatStep(level, mob, worldData);
            return;
        }
        enemy = findEnemy(level, mob, ownFaction);
        if (enemy != null) {
            objective = null;
            mob.setTarget(enemy);
            if (mob.distanceToSqr(enemy) <= REACH * REACH) {
                mob.getNavigation().stop();
                if (attackCooldown <= 0) {
                    if (mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) != null
                            ? mob.doHurtTarget(enemy)
                            : enemy.hurt(mob.damageSources().mobAttack(mob), MELEE_FALLBACK_DAMAGE)) {
                        attackCooldown = ATTACK_COOLDOWN;
                    }
                }
            } else {
                mob.getNavigation().moveTo(enemy, 1.15);
            }
            return;
        }
        if (mob.getTarget() != null) {
            mob.setTarget(null);
        }
        if (advanceTarget(level, mob, ownFaction)) {
            return;
        }
        if (post == null) {
            post = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        }
        if (post != null && post.distSqr(mob.blockPosition()) > PATROL_LEASH * PATROL_LEASH) {
            mob.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.0);
        }
    }

    /** Marches home; the squad stops once it is close to its own storage. */
    private void retreatStep(ServerLevel level, Mob mob, FactionWorldData worldData) {
        if (post == null) {
            post = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        }
        if (post == null) {
            mob.getNavigation().stop();
            return;
        }
        if (post.distSqr(mob.blockPosition()) > RETREAT_HOLD * RETREAT_HOLD) {
            mob.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.3);
        } else {
            mob.getNavigation().stop();
        }
    }

    /**
     * In a war without local enemies the squad marches toward the nearest
     * storage of the enemy faction; returns true while it has an objective.
     */
    private boolean advanceTarget(ServerLevel level, Mob mob, String ownFaction) {
        FactionSaveData data = FactionSaveData.get(level.getServer());
        BlockPos best = null;
        for (Faction other : data.factions().values()) {
            String otherId = other.id().value();
            if (otherId.equals(ownFaction) || !data.diplomacy().state(ownFaction, otherId).isAtWar()) {
                continue;
            }
            FactionWorldData enemyWorld = data.getWorldData(otherId);
            if (enemyWorld == null) {
                continue;
            }
            BlockPos store = enemyWorld.nearestStorage(level.dimension(), mob.blockPosition());
            if (store == null || store.distSqr(mob.blockPosition()) > ADVANCE_MAX * ADVANCE_MAX) {
                continue;
            }
            if (best == null || store.distSqr(mob.blockPosition()) < best.distSqr(mob.blockPosition())) {
                best = store;
            }
        }
        objective = best;
        if (objective == null) {
            return false;
        }
        if (objective.distSqr(mob.blockPosition()) > ADVANCE_HOLD * ADVANCE_HOLD) {
            mob.getNavigation().moveTo(objective.getX() + 0.5, objective.getY(), objective.getZ() + 0.5, 1.05);
        } else {
            mob.getNavigation().stop();
        }
        return true;
    }

    @Nullable
    private LivingEntity findEnemy(ServerLevel level, Mob mob, String ownFaction) {
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(SCAN_RANGE))) {
            if (e == mob || !e.isAlive() || !(e instanceof Mob)) {
                continue;
            }
            String otherFaction = dev.factions.war.member.MembershipAttachments.get(e).factionId();
            if (otherFaction.isBlank() || otherFaction.equals(ownFaction)) {
                continue;
            }
            if (!FactionSaveData.get(level.getServer()).diplomacy()
                    .state(ownFaction, otherFaction).isAtWar()) {
                continue;
            }
            double d = e.distanceToSqr(mob);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    @Override
    public String phaseDebug() {
        if (retreating) {
            return "RETREAT";
        }
        if (enemy != null) {
            return "GARRISON_FIGHT";
        }
        return objective != null ? "ADVANCE" : "GARRISON";
    }

    @Nullable
    @Override
    public BlockPos targetDebug() {
        if (enemy != null) {
            return enemy.blockPosition();
        }
        if (retreating) {
            return post;
        }
        return objective != null ? objective : post;
    }
}
