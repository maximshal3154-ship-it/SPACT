package dev.factions.war.trade;

import dev.factions.war.diplomacy.DiplomacyState;
import dev.factions.war.economy.Currency;
import dev.factions.war.economy.PriceModel;
import dev.factions.war.job.VacancyModel;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Pure caravan planning (spec 9, 10): given real stock counts of two factions,
 * their relation and the destination's actual currency reserves, decide what a
 * caravan should carry and what the destination is expected to pay. No world
 * access, so the decision rules are unit-testable (spec 39).
 */
public final class CaravanPlanner {

    /** Goods factions trade: food, wood and bulk materials (never currency metals). */
    public static final TreeSet<String> TRADE_ITEMS = new TreeSet<>();

    static {
        TRADE_ITEMS.addAll(VacancyModel.FOOD_ITEMS);
        TRADE_ITEMS.addAll(VacancyModel.WOOD_ITEMS);
        TRADE_ITEMS.add("minecraft:coal");
        TRADE_ITEMS.add("minecraft:stone");
        TRADE_ITEMS.add("minecraft:cobblestone");
    }

    private static final List<String> SORTED_TRADE_ITEMS = List.copyOf(TRADE_ITEMS);

    private CaravanPlanner() {
    }

    public record Plan(String item, int count, int pricePerUnit) {
        public int totalValue() {
            return count * pricePerUnit;
        }
    }

    /**
     * @param fromCounts    aggregated stock of the origin faction
     * @param toCounts      aggregated stock of the destination faction
     * @param relation      current pairwise relation value [-100, 100]
     * @param destIronMinor destination currency reserves in minor iron units
     * @param capacity      max items one caravan can carry
     * @param targetStock   stock level treated as comfortable on both sides
     * @param scarcityStep  currency added per missing unit below target
     * @return the most valuable feasible trade, or null when nothing qualifies
     */
    @Nullable
    public static Plan plan(Map<String, Integer> fromCounts, Map<String, Integer> toCounts,
                            int relation, int destIronMinor, int capacity,
                            int targetStock, int scarcityStep) {
        DiplomacyState state = DiplomacyState.of(relation);
        if (state.isAtWar() || state == DiplomacyState.HOSTILE) {
            return null;
        }
        Plan best = null;
        for (String item : SORTED_TRADE_ITEMS) {
            int from = fromCounts.getOrDefault(item, 0);
            int to = toCounts.getOrDefault(item, 0);
            int surplus = from - targetStock;
            int gap = targetStock - to;
            if (surplus <= 0 || gap <= 0) {
                continue;
            }
            int count = Math.min(Math.min(surplus, gap), capacity);
            int price = PriceModel.price(item, to, targetStock, scarcityStep);
            if (price <= 0) {
                continue;
            }
            int affordable = destIronMinor / price;
            count = Math.min(count, affordable);
            if (count <= 0) {
                continue;
            }
            int value = count * price;
            if (best == null || value > best.totalValue()) {
                best = new Plan(item, count, price);
            }
        }
        return best;
    }

    /** Value of currency items in counts (iron scale, minor units, spec 8.1-8.2). */
    public static int ironMinorValue(Map<String, Integer> counts) {
        int total = 0;
        for (Currency c : Currency.values()) {
            if (c.scale() == Currency.MetalScale.IRON) {
                total += counts.getOrDefault(c.itemId(), 0) * c.baseValue();
            }
        }
        return total;
    }
}
