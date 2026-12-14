package dev.factions.war.work;

import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A job's physical work session (spec 6, 7). Sessions are small state machines
 * ticked with the NPC brain; navigation runs between ticks. Implementations
 * move real items only.
 */
public interface WorkSession {

    void tick(MinecraftServer server, ServerLevel level, Mob mob,
              MemberProfile profile, List<ItemStack> carried, FactionWorldData worldData);

    /** Short debug string for /faction npc (phase name). */
    String phaseDebug();

    /** Current work target for /faction npc, or null. */
    @Nullable
    BlockPos targetDebug();
}
