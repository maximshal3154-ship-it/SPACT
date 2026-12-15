package dev.factions.war.military;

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
 * Garrison duty for militia (spec 17.3, 18): patrol near the faction storage
 * and engage members of factions at war in melee. Vanilla villagers have no
 * attack goals, so hits land through Mob.doHurtTarget on a short cooldown.
 * Archers carry real bows, but ranged shooting is not implemented yet.
 */
public class GarrisonSession implements WorkSession {

    private static final double PATROL_LEASH = 24.0;
    private static final double REACH = 3.0;
    private static final double SCAN_RANGE = 16.0;
    private static final int ATTACK_COOLDOWN = 20;

    private int attackCooldown;
    @Nullable
    private BlockPos post;
    @Nullable
    private LivingEntity enemy;

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        String ownFaction = dev.factions.war.member.MembershipAttachments.get(mob).factionId();
        enemy = findEnemy(level, mob, ownFaction);
        if (enemy != null) {
            mob.setTarget(enemy);
            if (mob.distanceToSqr(enemy) <= REACH * REACH) {
                mob.getNavigation().stop();
                if (attackCooldown <= 0 && mob.doHurtTarget(enemy)) {
                    attackCooldown = ATTACK_COOLDOWN;
                }
            } else {
                mob.getNavigation().moveTo(enemy, 1.15);
            }
            return;
        }
        if (mob.getTarget() != null) {
            mob.setTarget(null);
        }
        if (post == null) {
            post = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        }
        if (post != null && post.distSqr(mob.blockPosition()) > PATROL_LEASH * PATROL_LEASH) {
            mob.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.0);
        }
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
        return enemy != null ? "GARRISON_FIGHT" : "GARRISON";
    }

    @Nullable
    @Override
    public BlockPos targetDebug() {
        return enemy != null ? enemy.blockPosition() : post;
    }
}
