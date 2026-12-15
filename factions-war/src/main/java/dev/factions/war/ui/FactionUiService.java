package dev.factions.war.ui;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.economy.ExchangeManager;
import dev.factions.war.economy.PriceModel;
import dev.factions.war.economy.StorageManager;
import dev.factions.war.economy.TreasuryManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.military.BattleManager;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Builds UI payloads from live server data (stage 18). Mirrors the
 * /faction economy | army | social | chronicle command content so screens show
 * real state, never invented numbers.
 */
public final class FactionUiService {

    public static final String KIND_CHRONICLE = "chronicle";
    public static final String KIND_DIPLOMACY = "diplomacy";
    public static final String KIND_MAP = "map";
    public static final String KIND_ECONOMY = "economy";
    public static final String KIND_ARMY = "army";
    public static final String KIND_SOCIAL = "social";

    public static final int CHRONICLE_LIMIT = 60;

    private FactionUiService() {
    }

    public static FactionUiPayload build(MinecraftServer server, String kind, Faction faction) {
        return switch (kind) {
            case KIND_CHRONICLE -> chronicle(server);
            case KIND_DIPLOMACY -> diplomacy(server);
            case KIND_MAP -> map(server);
            case KIND_ECONOMY -> faction == null ? null : economy(server, faction);
            case KIND_ARMY -> faction == null ? null : army(server, faction);
            case KIND_SOCIAL -> faction == null ? null : social(server, faction);
            default -> null;
        };
    }

    public static FactionUiPayload chronicle(MinecraftServer server) {
        List<ChronicleEvent> events = FactionSaveData.get(server).chronicle();
        return new FactionUiPayload(KIND_CHRONICLE, "",
                UiText.chronicleLines(events, CHRONICLE_LIMIT), List.of(), List.of());
    }

    public static FactionUiPayload diplomacy(MinecraftServer server) {
        FactionSaveData data = FactionSaveData.get(server);
        Map<String, String> names = factionNames(data);
        List<String> lines = new ArrayList<>();
        for (String id : names.keySet()) {
            lines.add("== " + id + " ==");
            lines.addAll(UiText.diplomacyLines(data.diplomacy().relationsOf(id), names));
        }
        if (names.isEmpty()) {
            lines.add("-");
        }
        return new FactionUiPayload(KIND_DIPLOMACY, "", lines, List.of(), List.of());
    }

    public static FactionUiPayload map(MinecraftServer server) {
        FactionSaveData data = FactionSaveData.get(server);
        List<MapData.Point> points = new ArrayList<>();
        Map<String, MapData.Point> byId = new LinkedHashMap<>();
        List<MapData.Pair> pairs = new ArrayList<>();
        List<String> ids = new ArrayList<>(data.factions().keySet());
        java.util.Collections.sort(ids);
        for (String id : ids) {
            Faction f = data.factions().get(id);
            MapData.Point point = pointOf(f);
            points.add(point);
            byId.put(id, point);
        }
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                String a = ids.get(i);
                String b = ids.get(j);
                pairs.add(new MapData.Pair(a, b, data.diplomacy().relation(a, b)));
            }
        }
        return new FactionUiPayload(KIND_MAP, "", List.of(),
                MapData.dots(points), MapData.warLines(pairs, byId));
    }

    public static FactionUiPayload economy(MinecraftServer server, Faction faction) {
        FactionSaveData data = FactionSaveData.get(server);
        FactionWorldData worldData = data.getOrCreateWorldData(faction.id().toString());
        Map<String, Integer> counts = StorageManager.countItems(server, worldData);
        int breadStock = counts.getOrDefault("minecraft:bread", 0);
        int breadPrice = PriceModel.price("minecraft:bread", breadStock,
                FactionsWarConfig.FOOD_PRICE_TARGET_STOCK.get(),
                FactionsWarConfig.FOOD_PRICE_SCARCITY_STEP.get());
        int exchangeRate = ExchangeManager.currentRate(server, worldData);

        List<String> lines = new ArrayList<>();
        lines.add("Bread stock: " + breadStock + ", price: " + breadPrice);
        lines.add("Gold/Iron exchange rate: " + exchangeRate);
        lines.add("Pending producer pay: " + worldData.pendingProducerPay());
        lines.add("Tax rate: " + FactionsWarConfig.TAX_RATE_PERCENT.get() + "%");
        TreasuryManager.Report report = TreasuryManager.audit(server, faction);
        if (report != null) {
            lines.add("Treasury: gold " + report.totalGoldMinor + " minor, iron "
                    + report.totalIronMinor + " minor, diamonds " + report.diamonds);
            Map<String, Integer> items = new TreeMap<>();
            for (Map.Entry<dev.factions.war.economy.Currency, Integer> e : report.itemCounts.entrySet()) {
                items.put(e.getKey().name(), e.getValue());
            }
            for (Map.Entry<String, Integer> e : items.entrySet()) {
                lines.add("  " + e.getKey() + " x" + e.getValue());
            }
        } else {
            lines.add("Treasury: not linked");
        }
        lines.add("Businesses: " + worldData.businessCount());
        return new FactionUiPayload(KIND_ECONOMY, faction.name(), lines, List.of(), List.of());
    }

    public static FactionUiPayload army(MinecraftServer server, Faction faction) {
        FactionSaveData data = FactionSaveData.get(server);
        List<dev.factions.war.military.MilitiaMember> roster =
                data.getOrCreateWorldData(faction.id().toString()).militia();
        List<String> lines = new ArrayList<>();
        lines.add("Militia: " + roster.size());
        for (dev.factions.war.military.MilitiaMember m : roster) {
            lines.add("  " + shortId(m.uuid()) + " " + m.priorProfession() + " -> " + m.klass());
        }
        BattleManager.BattleView view = BattleManager.battleOf(faction.id().toString());
        if (view == null) {
            lines.add("Battle: none");
        } else {
            dev.factions.war.military.Battle b = view.battle();
            int alive = view.firstSide() ? b.aliveA() : b.aliveB();
            int casualties = view.firstSide() ? b.casualtiesA() : b.casualtiesB();
            int morale = view.firstSide() ? b.moraleA() : b.moraleB();
            lines.add("Battle vs " + view.opponent() + ": alive " + alive
                    + ", casualties " + casualties + ", morale " + morale);
        }
        return new FactionUiPayload(KIND_ARMY, faction.name(), lines, List.of(), List.of());
    }

    public static FactionUiPayload social(MinecraftServer server, Faction faction) {
        FactionSaveData data = FactionSaveData.get(server);
        List<Integer> loyalties = new ArrayList<>();
        List<Map.Entry<UUID, MemberProfile>> members = new ArrayList<>();
        for (UUID member : faction.members()) {
            MemberProfile profile = data.getOrCreateProfile(member, faction.id().toString(), 0L);
            loyalties.add(profile.loyalty());
            members.add(Map.entry(member, profile));
        }
        members.sort((x, y) -> Integer.compare(x.getValue().loyalty(), y.getValue().loyalty()));
        int unrest = dev.factions.war.social.UnrestPolicy.unrest(loyalties);
        int avg = loyalties.isEmpty() ? 100
                : loyalties.stream().mapToInt(Integer::intValue).sum() / loyalties.size();

        List<String> lines = new ArrayList<>();
        lines.add("Unrest: " + unrest + "%, avg loyalty: " + avg
                + ", unrest passes: " + faction.unrestPasses());
        lines.add("Dynasty: " + (faction.dynasty().isEmpty() ? "-" : faction.dynasty())
                + ", leader: " + (faction.leader() == null ? "-"
                : UiText.memberLabel(profileName(data, faction.leader()), shortId(faction.leader()))));
        for (Map.Entry<UUID, MemberProfile> e : members) {
            lines.add("  " + UiText.memberLabel(profileName(data, e.getKey()), shortId(e.getKey()))
                    + " loyalty " + e.getValue().loyalty() + " " + e.getValue().profession());
        }
        return new FactionUiPayload(KIND_SOCIAL, faction.name(), lines, List.of(), List.of());
    }

    private static MapData.Point pointOf(Faction f) {
        if (f.capitalPos() == null) {
            return new MapData.Point(f.id().toString(), f.name(), f.color(), null, null, null);
        }
        return new MapData.Point(f.id().toString(), f.name(), f.color(),
                f.capitalDimension() == null ? null : f.capitalDimension().location().toString(),
                f.capitalPos().getX(), f.capitalPos().getZ());
    }

    private static Map<String, String> factionNames(FactionSaveData data) {
        Map<String, String> names = new TreeMap<>();
        for (Map.Entry<String, Faction> e : data.factions().entrySet()) {
            names.put(e.getKey(), e.getValue().name());
        }
        return names;
    }

    private static String profileName(FactionSaveData data, UUID member) {
        MemberProfile profile = data.getProfile(member);
        return profile == null ? null : profile.name();
    }

    private static String shortId(UUID uuid) {
        return uuid.toString().substring(0, 8);
    }
}
