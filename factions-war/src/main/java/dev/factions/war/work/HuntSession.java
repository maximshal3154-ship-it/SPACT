package dev.factions.war.work;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Hunter work session (stage 20.6): physically hunts real vanilla animals
 * with melee attacks, collects the real drops and delivers them to the
 * faction storage. No invented loot — only what the animal drops on death.
 */
public class HuntSession implements WorkSession {

    private enum Phase { SCAN, GO, HUNT, COLLECT, DELIVER }

    private static final double REACH = 3.2;

    private Phase phase = Phase.SCAN;
    @Nullable
    private BlockPos target;
    private int idleTicks;
    private int strikes;

    @Override
    public void tick(MinecraftServer server, ServerLevel level, Mob mob,
                     MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        switch (phase) {
            case SCAN -> scan(level, mob);
            case GO -> go(mob, level);
            case HUNT -> hunt(level, mob, profile);
            case COLLECT -> collect(level, mob, carried);
            case DELIVER -> deliver(server, level, mob, profile, carried, worldData);
        }
    }

    private void scan(ServerLevel level, Mob mob) {
        if (target != null && target.distSqr(mob.blockPosition()) < 64.0 * 64.0
                && !level.getEntitiesOfClass(Animal.class,
                net.minecraft.world.phys.AABB.encapsulatingFullBlocks(target, target.offset(1, 1, 1)).inflate(3.0),
                Animal::isAlive).isEmpty()) {
            phase = Phase.GO;
            return;
        }
        List<Animal> animals = level.getEntitiesOfClass(Animal.class,
                mob.getBoundingBox().inflate(32.0), a -> a.isAlive() && a.isBaby() == false);
        Animal best = null;
        double bestDist = Double.MAX_VALUE;
        for (Animal a : animals) {
            double d = a.blockPosition().distSqr(mob.blockPosition());
            if (d < bestDist) {
                bestDist = d;
                best = a;
            }
        }
        if (best == null) {
            if (++idleTicks >= 10) {
                idleTicks = 0;
                phase = Phase.SCAN;
            }
            return;
        }
        target = best.blockPosition();
        phase = Phase.GO;
    }

    private void go(Mob mob, ServerLevel level) {
        if (target == null) {
            phase = Phase.SCAN;
            return;
        }
        // Re-acquire the living animal near the remembered spot.
        List<Animal> nearby = level.getEntitiesOfClass(Animal.class,
                net.minecraft.world.phys.AABB.encapsulatingFullBlocks(target, target.offset(1, 1, 1)).inflate(12.0),
                Animal::isAlive);
        if (nearby.isEmpty()) {
            target = null;
            phase = Phase.SCAN;
            return;
        }
        Animal prey = nearby.get(0);
        target = prey.blockPosition();
        double dist = Math.sqrt(target.distSqr(mob.blockPosition()));
        if (dist <= REACH) {
            mob.getNavigation().stop();
            phase = Phase.HUNT;
            return;
        }
        mob.getNavigation().moveTo(target.getX() + 0.5, target.getY() + 0.5,
                target.getZ() + 0.5, 1.15);
    }

    private void hunt(ServerLevel level, Mob mob, MemberProfile profile) {
        Animal prey = level.getEntitiesOfClass(Animal.class,
                mob.getBoundingBox().inflate(REACH + 1.5), Animal::isAlive)
                .stream().findFirst().orElse(null);
        if (prey == null) {
            phase = Phase.COLLECT;
            return;
        }
        if (++strikes < 8) { // pace attacks; animal health does the rest
            mob.getLookControl().setLookAt(prey);
            if (strikes % 8 == 0 || strikes == 1) {
                mob.swing(InteractionHand.MAIN_HAND);
                DamageSource src = level.damageSources().mobAttack(mob);
                prey.hurt(src, 3.0f + profile.skill(MemberProfile.SKILL_FARMING) / 50f);
            }
            return;
        }
        strikes = 0;
        target = null;
        phase = Phase.COLLECT;
    }

    private void collect(ServerLevel level, Mob mob, List<ItemStack> carried) {
        List<net.minecraft.world.entity.item.ItemEntity> drops =
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        mob.getBoundingBox().inflate(4.0),
                        net.minecraft.world.entity.item.ItemEntity::isAlive);
        for (var drop : drops) {
            if (carried.size() >= dev.factions.war.config.FactionsWarConfig.CARRY_STACK_LIMIT.get()) {
                break;
            }
            carried.add(drop.getItem().copy());
            drop.discard();
        }
        if (drops.isEmpty() && ++idleTicks >= 3) {
            idleTicks = 0;
            phase = carried.isEmpty() ? Phase.SCAN : Phase.DELIVER;
        } else if (!drops.isEmpty()) {
            idleTicks = 0;
        }
    }

    private void deliver(MinecraftServer server, ServerLevel level, Mob mob,
                         MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData) {
        if (carried.isEmpty()) {
            phase = Phase.SCAN;
            return;
        }
        BlockPos storage = worldData.nearestStorage(level.dimension(), mob.blockPosition());
        if (storage == null) {
            GatherSession.dropCarried(level, mob, carried);
            phase = Phase.SCAN;
            return;
        }
        if (storage.distSqr(mob.blockPosition()) > 9.0) {
            mob.getNavigation().moveTo(storage.getX() + 0.5, storage.getY(),
                    storage.getZ() + 0.5, 1.1);
            return;
        }
        GatherSession.deliverCarried(server, level, mob, carried, worldData);
        profile.addSkill(MemberProfile.SKILL_FARMING, 1);
        profile.memory().recordEpisode("hunting", true, 2.0f);
        phase = Phase.SCAN;
    }

    @Override
    public String phaseDebug() {
        return phase.toString();
    }

    @Override
    @Nullable
    public BlockPos targetDebug() {
        return target;
    }
}
