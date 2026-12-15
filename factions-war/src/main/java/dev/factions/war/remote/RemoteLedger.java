package dev.factions.war.remote;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.ArrayList;
import java.util.List;

/**
 * Deferred work ledger of one faction (stage 17, spec 32, 7.3): work simulated
 * abstractly while the settlement is unloaded, executed against REAL
 * containers/blocks as soon as the target chunk is loaded again. Nothing here
 * is a resource source: pending food is withdrawn from real storages, pending
 * ore is delivered only when the real ore block still exists and is then
 * removed. Tools consumed remotely are deducted from real inventories on
 * reconciliation.
 */
public class RemoteLedger {

    /** Ore block queued for remote delivery; verified against the real world. */
    public record OreEntry(String dimension, long pos, long queuedAt) {

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("dim", dimension);
            tag.putLong("pos", pos);
            tag.putLong("at", queuedAt);
            return tag;
        }

        public static OreEntry load(CompoundTag tag) {
            return new OreEntry(tag.getString("dim"), tag.getLong("pos"), tag.getLong("at"));
        }
    }

    /** Food units (items) to withdraw from real storages when they load. */
    private int pendingFoodUnits;

    private final List<OreEntry> pendingOre = new ArrayList<>();

    /** Pickaxes the faction owned at its last loaded reconciliation. */
    private int pickaxes;

    /** Wear accumulated by remote mining; one tool covers config uses. */
    private int toolWear;

    /** Game day of the last queued remote meal cycle. */
    private long lastFoodDay = -1;

    public int pendingFoodUnits() {
        return pendingFoodUnits;
    }

    public void setPendingFoodUnits(int units) {
        this.pendingFoodUnits = Math.max(0, units);
    }

    public void addPendingFoodUnits(int units) {
        this.pendingFoodUnits = Math.max(0, this.pendingFoodUnits + units);
    }

    public List<OreEntry> pendingOre() {
        return List.copyOf(pendingOre);
    }

    public void queueOre(String dimension, long pos, long queuedAt) {
        pendingOre.add(new OreEntry(dimension, pos, queuedAt));
    }

    public void removeOre(OreEntry entry) {
        pendingOre.remove(entry);
    }

    public int pickaxes() {
        return pickaxes;
    }

    public void setPickaxes(int pickaxes) {
        this.pickaxes = Math.max(0, pickaxes);
    }

    public int toolWear() {
        return toolWear;
    }

    public void addToolWear(int wear) {
        this.toolWear = Math.max(0, this.toolWear + wear);
    }

    public void setToolWear(int wear) {
        this.toolWear = Math.max(0, wear);
    }

    public long lastFoodDay() {
        return lastFoodDay;
    }

    public void setLastFoodDay(long day) {
        this.lastFoodDay = day;
    }

    /** Blocks that can still be mined remotely with the tracked tool budget. */
    public int toolBudgetBlocks(int usesPerTool) {
        return Math.max(0, pickaxes * Math.max(1, usesPerTool) - toolWear);
    }

    /** Replaces this ledger's state with the loaded one (keeps identity). */
    public void copyFrom(RemoteLedger other) {
        this.pendingFoodUnits = other.pendingFoodUnits;
        this.pendingOre.clear();
        this.pendingOre.addAll(other.pendingOre);
        this.pickaxes = other.pickaxes;
        this.toolWear = other.toolWear;
        this.lastFoodDay = other.lastFoodDay;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("foodUnits", pendingFoodUnits);
        tag.putInt("pickaxes", pickaxes);
        tag.putInt("toolWear", toolWear);
        tag.putLong("foodDay", lastFoodDay);
        ListTag ore = new ListTag();
        for (OreEntry e : pendingOre) {
            ore.add(e.save());
        }
        tag.put("ore", ore);
        return tag;
    }

    public static RemoteLedger load(CompoundTag tag) {
        RemoteLedger ledger = new RemoteLedger();
        ledger.pendingFoodUnits = Math.max(0, tag.getInt("foodUnits"));
        ledger.pickaxes = Math.max(0, tag.getInt("pickaxes"));
        ledger.toolWear = Math.max(0, tag.getInt("toolWear"));
        ledger.lastFoodDay = tag.getLong("foodDay");
        if (tag.contains("ore")) {
            ListTag ore = tag.getList("ore", StringTag.TAG_COMPOUND);
            for (int i = 0; i < ore.size(); i++) {
                ledger.pendingOre.add(OreEntry.load(ore.getCompound(i)));
            }
        }
        return ledger;
    }
}
