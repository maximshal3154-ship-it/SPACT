package dev.factions.war.military;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.diplomacy.DiplomacyManager;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Battle tracking and sieges (spec 19, 20). One Battle per warring faction
 * pair; morale comes from BattlePolicy and a collapsing side retreats home.
 * When attackers hold an undefended enemy storage for enough passes they loot
 * it by physically moving real stacks into their own storages.
 */
public final class BattleManager {

    private static final int CONTACT_RANGE = 32;
    private static final int DEFENSE_RANGE = 24;
    private static final int SIEGE_RANGE = 8;
    private static final int RETREAT_TICKS = 1200;
    private static final int SIEGE_STACKS_PER_PASS = 9;

    private static final Map<String, Battle> BATTLES = new HashMap<>();
    private static final Map<UUID, Long> RETREAT_ORDERS = new HashMap<>();
    private static final Map<String, Integer> SIEGE_PASSES = new HashMap<>();
    /** Process-memory battle results consumed by the social pass (stage 16). */
    private static final Map<String, Outcome> OUTCOMES = new HashMap<>();

    /** A finished battle: fewer casualties wins; true = the side won. */
    public record Outcome(long until, boolean won) {
    }

    /** Result of the faction's last finished battle, null when none is recent. */
    @Nullable
    public static Boolean recentOutcome(String factionId, long now) {
        Outcome outcome = OUTCOMES.get(factionId);
        if (outcome == null || now > outcome.until()) {
            OUTCOMES.remove(factionId);
            return null;
        }
        return outcome.won();
    }

    public record BattleView(Battle battle, boolean firstSide, String opponent) {
    }

    private BattleManager() {
    }

    public static int nextInterval() {
        return Math.max(100, FactionsWarConfig.BATTLE_INTERVAL.get());
    }

    /** Periodic pass (throttled by BrainManager). */
    public static void tick(MinecraftServer server) {
        if (!FactionsWarConfig.BATTLES_ENABLED.get()) {
            BATTLES.clear();
            RETREAT_ORDERS.clear();
            SIEGE_PASSES.clear();
            return;
        }
        FactionSaveData data = FactionSaveData.get(server);
        ServerLevel overworld = server.overworld();
        long now = overworld.getGameTime();
        RETREAT_ORDERS.values().removeIf(expiry -> now > expiry);

        List<Faction> factions = new ArrayList<>(data.factions().values());
        factions.sort(java.util.Comparator.comparing(f -> f.id().value()));
        Set<String> warKeys = new HashSet<>();
        for (int i = 0; i < factions.size(); i++) {
            for (int j = i + 1; j < factions.size(); j++) {
                String a = factions.get(i).id().value();
                String b = factions.get(j).id().value();
                if (!data.diplomacy().state(a, b).isAtWar()) {
                    continue;
                }
                String key = DiplomacyManager.pairKey(a, b);
                warKeys.add(key);
                FactionWorldData worldA = data.getWorldData(a);
                FactionWorldData worldB = data.getWorldData(b);
                if (worldA == null || worldB == null) {
                    continue;
                }
                List<Mob> armedA = armedMembers(server, worldA);
                List<Mob> armedB = armedMembers(server, worldB);
                Battle battle = BATTLES.get(key);
                if (!inContact(armedA, armedB)) {
                    if (battle != null && battle.onNoContact()) {
                        finish(data, key, a, b, battle, now);
                    }
                    if (FactionsWarConfig.SIEGE_ENABLED.get()) {
                        checkSiege(server, data, overworld, a, b, armedA, armedB, now);
                        checkSiege(server, data, overworld, b, a, armedB, armedA, now);
                    }
                    continue;
                }
                if (battle == null) {
                    battle = new Battle(now, armedA.size(), armedB.size());
                    BATTLES.put(key, battle);
                    data.addChronicleEvent(new ChronicleEvent(now, ChronicleEvent.TYPE_BATTLE,
                            "faction.battle_started", List.of(a, b),
                            armedA.size() + " vs " + armedB.size()));
                }
                battle.onContact();
                battle.updateCounts(armedA.size(), armedB.size());
                checkRetreat(data, a, b, battle, true, armedA, now);
                checkRetreat(data, b, a, battle, false, armedB, now);
                if (armedA.isEmpty() || armedB.isEmpty() || battle.bothRetreated()) {
                    finish(data, key, a, b, battle, now);
                }
            }
        }
        BATTLES.keySet().removeIf(k -> !warKeys.contains(k));
        SIEGE_PASSES.keySet().removeIf(k -> !warKeys.contains(k.substring(0, k.indexOf('>'))));
    }

    /** Militia members of one faction that exist as living mobs in the overworld. */
    private static List<Mob> armedMembers(MinecraftServer server, FactionWorldData worldData) {
        List<Mob> out = new ArrayList<>();
        ServerLevel overworld = server.overworld();
        for (MilitiaMember member : worldData.militia()) {
            if (overworld.getEntity(member.uuid()) instanceof Mob mob
                    && mob.isAlive() && !mob.isRemoved()) {
                out.add(mob);
            }
        }
        return out;
    }

    private static boolean inContact(List<Mob> armedA, List<Mob> armedB) {
        for (Mob a : armedA) {
            for (Mob b : armedB) {
                if (a.level() == b.level() && a.distanceToSqr(b) <= CONTACT_RANGE * CONTACT_RANGE) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void checkRetreat(FactionSaveData data, String factionId, String enemyId,
                                     Battle battle, boolean sideA, List<Mob> armed, long now) {
        if (armed.isEmpty() || (sideA ? battle.retreatedA() : battle.retreatedB())) {
            return;
        }
        int morale = sideA ? battle.moraleA() : battle.moraleB();
        if (!BattlePolicy.retreatWanted(morale, FactionsWarConfig.RETREAT_MORALE.get())) {
            return;
        }
        battle.markRetreated(sideA);
        for (Mob mob : armed) {
            RETREAT_ORDERS.put(mob.getUUID(), now + RETREAT_TICKS);
        }
        data.addChronicleEvent(new ChronicleEvent(now, ChronicleEvent.TYPE_BATTLE,
                "faction.retreat", List.of(factionId, enemyId), "morale " + morale));
    }

    private static void checkSiege(MinecraftServer server, FactionSaveData data, ServerLevel overworld,
                                   String attackerId, String defenderId,
                                   List<Mob> armedAttackers, List<Mob> armedDefenders, long now) {
        if (armedAttackers.isEmpty()) {
            return;
        }
        FactionWorldData defWorld = data.getWorldData(defenderId);
        if (defWorld == null) {
            return;
        }
        for (BlockPos pos : List.copyOf(defWorld.storagesIn(overworld.dimension()))) {
            if (!overworld.isLoaded(pos)) {
                continue;
            }
            String key = DiplomacyManager.pairKey(attackerId, defenderId) + ">" + pos.asLong();
            if (inRange(armedDefenders, pos, DEFENSE_RANGE)) {
                SIEGE_PASSES.remove(key);
                continue;
            }
            if (!inRange(armedAttackers, pos, SIEGE_RANGE)) {
                continue;
            }
            int passes = SIEGE_PASSES.merge(key, 1, Integer::sum);
            if (passes < FactionsWarConfig.SIEGE_LOOT_PASSES.get()) {
                continue;
            }
            SIEGE_PASSES.remove(key);
            loot(server, data, overworld, attackerId, defenderId, pos, now);
        }
    }

    private static boolean inRange(List<Mob> mobs, BlockPos pos, double range) {
        double r2 = range * range;
        for (Mob mob : mobs) {
            if (mob.blockPosition().distSqr(pos) <= r2) {
                return true;
            }
        }
        return false;
    }

    /**
     * Physically moves up to SIEGE_STACKS_PER_PASS stacks from the defender
     * storage into attacker storages; whatever does not fit goes back, so no
     * items are created or destroyed.
     */
    private static void loot(MinecraftServer server, FactionSaveData data, ServerLevel overworld,
                             String attackerId, String defenderId, BlockPos pos, long now) {
        FactionWorldData atkWorld = data.getWorldData(attackerId);
        if (atkWorld == null) {
            return;
        }
        List<ItemStack> moved = new ArrayList<>();
        int items = 0;
        for (int i = 0; i < SIEGE_STACKS_PER_PASS; i++) {
            ItemStack taken = StorageManager.withdrawFrom(overworld, pos, s -> true, 64);
            if (taken == null) {
                break;
            }
            items += taken.getCount();
            moved.add(taken);
        }
        if (moved.isEmpty()) {
            return;
        }
        BlockPos near = atkWorld.nearestStorage(overworld.dimension(), pos);
        if (near == null) {
            near = pos;
        }
        List<ItemStack> leftovers = StorageManager.deposit(
                server, atkWorld, overworld.dimension(), near, moved);
        if (!leftovers.isEmpty()) {
            items -= leftovers.stream().mapToInt(ItemStack::getCount).sum();
            StorageManager.deposit(server, data.getOrCreateWorldData(defenderId),
                    overworld.dimension(), pos, leftovers);
        }
        if (items <= 0) {
            return;
        }
        Faction defender = data.getFaction(defenderId);
        if (defender != null) {
            // What is taken from a foreign civilization is stolen property
            // (user request): the victim remembers and may seek revenge.
            defender.addGrudge(attackerId, items);
        }
        data.addChronicleEvent(new ChronicleEvent(now, ChronicleEvent.TYPE_STORAGE,
                "faction.owned_stolen", List.of(attackerId, defenderId),
                pos.getX() + " " + pos.getY() + " " + pos.getZ() + " items " + items));
    }

    private static void finish(FactionSaveData data, String key, String a, String b,
                               Battle battle, long now) {
        BATTLES.remove(key);
        if (battle.casualtiesA() != battle.casualtiesB()) {
            boolean aWon = battle.casualtiesA() < battle.casualtiesB();
            long until = now + 12000;
            OUTCOMES.put(a, new Outcome(until, aWon));
            OUTCOMES.put(b, new Outcome(until, !aWon));
        }
        data.addChronicleEvent(new ChronicleEvent(now, ChronicleEvent.TYPE_BATTLE,
                "faction.battle_ended", List.of(a, b),
                "A casualties " + battle.casualtiesA() + ", B casualties " + battle.casualtiesB()));
    }

    /** True while the militia member is under a retreat order (spec 19.3). */
    public static boolean isRetreating(UUID memberId, long now) {
        Long expiry = RETREAT_ORDERS.get(memberId);
        return expiry != null && now <= expiry;
    }

    @Nullable
    public static BattleView battleOf(String factionId) {
        for (Map.Entry<String, Battle> e : BATTLES.entrySet()) {
            String key = e.getKey();
            int sep = key.indexOf('|');
            if (sep < 0) {
                continue;
            }
            String a = key.substring(0, sep);
            String b = key.substring(sep + 1);
            if (a.equals(factionId)) {
                return new BattleView(e.getValue(), true, b);
            }
            if (b.equals(factionId)) {
                return new BattleView(e.getValue(), false, a);
            }
        }
        return null;
    }
}
