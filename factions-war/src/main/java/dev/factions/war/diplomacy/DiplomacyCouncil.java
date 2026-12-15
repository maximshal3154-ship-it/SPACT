package dev.factions.war.diplomacy;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.CurrencyPayout;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.trade.CaravanPlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Faction council diplomacy pass (spec 15.1, 21): relations drift while
 * nothing happens, wealthy factions send real iron gifts to thaw relations,
 * and prolonged wars end in peace offers. Every change goes through
 * DiplomacyOps so the chronicle records state transitions exactly once.
 */
public final class DiplomacyCouncil {

    private static final Map<String, Integer> WAR_PASSES = new HashMap<>();
    private static long cooldown = 1;

    private DiplomacyCouncil() {
    }

    public static long nextInterval() {
        return Math.max(100, FactionsWarConfig.DIPLO_INTERVAL.get());
    }

    public static void tick(MinecraftServer server) {
        FactionSaveData data = FactionSaveData.get(server);
        long now = server.overworld().getGameTime();
        Random random = new Random(now);
        List<String> ids = new ArrayList<>();
        data.factions().values().stream()
                .filter(f -> f.governanceMode().councilAllowed())
                .map(f -> f.id().value())
                .sorted()
                .forEach(ids::add);
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                tickPair(server, data, ids.get(i), ids.get(j), now, random);
            }
        }
        WAR_PASSES.keySet().removeIf(pair -> !pairAtWar(data, pair));
        tickUnions(server, data, ids, now);
    }

    /**
     * Endgame of the civilization struggle (user request): two AI factions
     * with a long alliance and no grudges unite into one civilization.
     */
    private static void tickUnions(MinecraftServer server, FactionSaveData data,
                                   List<String> ids, long now) {
        if (!FactionsWarConfig.UNION_ENABLED.get()) {
            return;
        }
        int threshold = FactionsWarConfig.UNION_RELATION.get();
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                String a = ids.get(i);
                String b = ids.get(j);
                if (data.diplomacy().state(a, b) != DiplomacyState.ALLIANCE) {
                    continue;
                }
                int relation = data.diplomacy().relation(a, b);
                Faction fa = data.getFaction(a);
                Faction fb = data.getFaction(b);
                if (fa == null || fb == null) {
                    continue;
                }
                boolean grudge = fa.grudgeFor(b) > 0 || fb.grudgeFor(a) > 0;
                boolean playerInvolved = fa.isPlayerKingdom() || fb.isPlayerKingdom();
                boolean atWarAnyone = atWar(data, a) || atWar(data, b);
                if (!UnionPolicy.canUnion(relation, threshold, atWarAnyone,
                        grudge ? 1 : 0, playerInvolved)) {
                    continue;
                }
                String[] pair = UnionPolicy.pickAbsorber(a, fa.members().size(),
                        b, fb.members().size());
                if (dev.factions.war.faction.FactionManager.union(server, data, pair[0], pair[1])) {
                    return;
                }
            }
        }
    }

    private static boolean atWar(FactionSaveData data, String factionId) {
        for (String otherId : data.factions().keySet()) {
            if (!otherId.equals(factionId)
                    && data.diplomacy().state(factionId, otherId).isAtWar()) {
                return true;
            }
        }
        return false;
    }

    private static boolean pairAtWar(FactionSaveData data, String pair) {
        String[] parts = pair.split("\\|", 2);
        return data.diplomacy().state(parts[0], parts[1]).isAtWar();
    }

    private static void tickPair(MinecraftServer server, FactionSaveData data,
                                 String a, String b, long now, Random random) {
        DiplomacyState state = data.diplomacy().state(a, b);
        int drift = DiplomacyPolicy.drift(state);
        if (drift != 0) {
            DiplomacyOps.adjust(data, a, b, drift, now);
            return;
        }
        if (state.isAtWar()) {
            String pair = DiplomacyManager.pairKey(a, b);
            int passes = WAR_PASSES.merge(pair, 1, Integer::sum);
            if (DiplomacyPolicy.peaceOfferWanted(state, passes, random)) {
                int delta = FactionsWarConfig.PEACE_OFFER_RELATION.get();
                DiplomacyOps.adjust(data, a, b, delta, now);
                data.addChronicleEvent(new ChronicleEvent(now,
                        ChronicleEvent.TYPE_TREATY,
                        "faction.peace_offer",
                        List.of(a, b),
                        "+" + delta + " relation"));
            }
            return;
        }
        int giftMinor = FactionsWarConfig.DIPLO_GIFT_MINOR.get();
        String sender = wealthier(data, server, a, b);
        if (sender == null) {
            return;
        }
        String receiver = sender.equals(a) ? b : a;
        if (!DiplomacyPolicy.giftWanted(state, ironMinor(data, server, sender), giftMinor, random)) {
            return;
        }
        sendGift(server, data, sender, receiver, giftMinor, now);
    }

    private static int ironMinor(FactionSaveData data, MinecraftServer server, String factionId) {
        FactionWorldData worldData = data.getOrCreateWorldData(factionId);
        return CaravanPlanner.ironMinorValue(StorageManager.countItems(server, worldData));
    }

    @Nullable
    private static String wealthier(FactionSaveData data, MinecraftServer server, String a, String b) {
        int ia = ironMinor(data, server, a);
        int ib = ironMinor(data, server, b);
        if (ia == ib) {
            return null;
        }
        return ia > ib ? a : b;
    }

    /**
     * A gift is real currency (spec 8.5): iron is physically withdrawn from the
     * sender's storages and deposited into the receiver's; relation improves
     * only when the items actually arrived.
     */
    private static void sendGift(MinecraftServer server, FactionSaveData data,
                                 String sender, String receiver, int giftMinor, long now) {
        FactionWorldData fromWorld = data.getOrCreateWorldData(sender);
        FactionWorldData toWorld = data.getOrCreateWorldData(receiver);
        List<BlockPos> storages = new ArrayList<>(fromWorld.storagesIn(server.overworld().dimension()));
        if (storages.isEmpty()) {
            return;
        }
        BlockPos anchor = storages.get(0);
        List<ItemStack> payment = new ArrayList<>();
        int taken = CurrencyPayout.take(server.overworld(), storages, giftMinor, payment);
        if (taken < giftMinor) {
            if (taken > 0) {
                StorageManager.deposit(server, fromWorld,
                        server.overworld().dimension(), anchor, payment);
            }
            return;
        }
        List<ItemStack> leftovers = StorageManager.deposit(server, toWorld,
                server.overworld().dimension(), anchor, payment);
        if (!leftovers.isEmpty()) {
            StorageManager.deposit(server, fromWorld,
                    server.overworld().dimension(), anchor, leftovers);
            return;
        }
        int delta = FactionsWarConfig.DIPLO_GIFT_RELATION.get();
        DiplomacyOps.adjust(data, sender, receiver, delta, now);
        data.addChronicleEvent(new ChronicleEvent(now,
                ChronicleEvent.TYPE_TREATY,
                "faction.diplomatic_gift",
                List.of(sender, receiver),
                giftMinor + " minor iron"));
    }
}
