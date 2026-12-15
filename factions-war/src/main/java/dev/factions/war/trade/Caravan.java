package dev.factions.war.trade;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * A caravan order (spec 10): real goods physically carried by one member from
 * an origin storage to another faction's storage, paid in real currency items
 * that the carrier brings back. Pure data (item ids as strings) so it stays
 * testable without registries; the world is only touched by CaravanSession.
 */
public class Caravan {

    public enum State {
        LOADING, OUT, DELIVERED, BACK, DONE, LOST;

        @Nullable
        public static State parse(String s) {
            try {
                return valueOf(s.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
    }

    private final long id;
    private final String fromFaction;
    private final String toFaction;
    private final ResourceKey<Level> dim;
    private final BlockPos fromPos;
    private final BlockPos toPos;
    private final String item;
    private final int count;
    private final int pricePerUnit;
    private final UUID carrier;
    private final long createdAt;
    private final String priorProfession;
    private int loaded;
    private int delivered;
    private int paidMinor;
    private State state = State.LOADING;

    public Caravan(long id, String fromFaction, String toFaction, ResourceKey<Level> dim,
                   BlockPos fromPos, BlockPos toPos, String item, int count,
                   int pricePerUnit, UUID carrier, long createdAt, String priorProfession) {
        this.id = id;
        this.fromFaction = fromFaction;
        this.toFaction = toFaction;
        this.dim = dim;
        this.fromPos = fromPos.immutable();
        this.toPos = toPos.immutable();
        this.item = item;
        this.count = count;
        this.pricePerUnit = pricePerUnit;
        this.carrier = carrier;
        this.createdAt = createdAt;
        this.priorProfession = priorProfession == null || priorProfession.isBlank()
                ? "unassigned" : priorProfession;
    }

    public long id() {
        return id;
    }

    public String fromFaction() {
        return fromFaction;
    }

    public String toFaction() {
        return toFaction;
    }

    public ResourceKey<Level> dim() {
        return dim;
    }

    public BlockPos fromPos() {
        return fromPos;
    }

    public BlockPos toPos() {
        return toPos;
    }

    public String item() {
        return item;
    }

    public int count() {
        return count;
    }

    public int pricePerUnit() {
        return pricePerUnit;
    }

    /** Total price in minor iron units the destination is expected to pay. */
    public int totalValue() {
        return count * pricePerUnit;
    }

    public UUID carrier() {
        return carrier;
    }

    public long createdAt() {
        return createdAt;
    }

    /** Profession to restore when the caravan ends (carriers are temporary, spec 5.1). */
    public String priorProfession() {
        return priorProfession;
    }

    public int loaded() {
        return loaded;
    }

    public void setLoaded(int loaded) {
        this.loaded = Math.max(0, loaded);
    }

    public int delivered() {
        return delivered;
    }

    public void setDelivered(int delivered) {
        this.delivered = Math.max(0, delivered);
    }

    /** Actually paid minor units (may be less than totalValue if funds ran out). */
    public int paidMinor() {
        return paidMinor;
    }

    public void addPaidMinor(int amount) {
        if (amount > 0) {
            paidMinor += amount;
        }
    }

    public State state() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public boolean active() {
        return state == State.LOADING || state == State.OUT
                || state == State.DELIVERED || state == State.BACK;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("id", id);
        tag.putString("from", fromFaction);
        tag.putString("to", toFaction);
        tag.putString("dim", dim.location().toString());
        tag.put("fromPos", net.minecraft.nbt.LongTag.valueOf(fromPos.asLong()));
        tag.put("toPos", net.minecraft.nbt.LongTag.valueOf(toPos.asLong()));
        tag.putString("item", item);
        tag.putInt("count", count);
        tag.putInt("price", pricePerUnit);
        tag.putString("carrier", carrier.toString());
        tag.putLong("createdAt", createdAt);
        tag.putString("prev", priorProfession);
        tag.putInt("loaded", loaded);
        tag.putInt("delivered", delivered);
        tag.putInt("paid", paidMinor);
        tag.putString("state", state.name());
        return tag;
    }

    @Nullable
    public static Caravan load(CompoundTag tag, HolderLookup.Provider registries) {
        try {
            ResourceKey<Level> dim = ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.parse(tag.getString("dim")));
            State state = State.parse(tag.getString("state"));
            if (state == null || tag.getString("item").isBlank()
                    || tag.getString("from").isBlank() || tag.getString("to").isBlank()
                    || tag.getString("carrier").isBlank()) {
                return null;
            }
            Caravan caravan = new Caravan(tag.getLong("id"),
                    tag.getString("from"), tag.getString("to"), dim,
                    BlockPos.of(tag.getLong("fromPos")), BlockPos.of(tag.getLong("toPos")),
                    tag.getString("item"), Math.max(1, tag.getInt("count")),
                    Math.max(0, tag.getInt("price")),
                    UUID.fromString(tag.getString("carrier")), tag.getLong("createdAt"),
                    tag.getString("prev"));
            caravan.loaded = Math.max(0, tag.getInt("loaded"));
            caravan.delivered = Math.max(0, tag.getInt("delivered"));
            caravan.paidMinor = Math.max(0, tag.getInt("paid"));
            caravan.state = state;
            return caravan;
        } catch (Exception ex) {
            return null;
        }
    }
}
