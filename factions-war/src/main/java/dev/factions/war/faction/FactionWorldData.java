package dev.factions.war.faction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-faction world data: linked storage containers and known ore deposits.
 * Storages are real vanilla containers registered by position; deposits are
 * positions of ore blocks actually found in the world (never invented).
 */
public class FactionWorldData {

    private final Map<ResourceKey<Level>, Set<BlockPos>> storages = new HashMap<>();
    private final Map<ResourceKey<Level>, List<BlockPos>> deposits = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<BlockPos, UUID>> bedClaims = new HashMap<>();

    public void linkStorage(ResourceKey<Level> dim, BlockPos pos) {
        storages.computeIfAbsent(dim, k -> new HashSet<>()).add(pos.immutable());
    }

    public Set<BlockPos> storagesIn(ResourceKey<Level> dim) {
        return storages.getOrDefault(dim, Set.of());
    }

    public Map<ResourceKey<Level>, Set<BlockPos>> allStorages() {
        return storages;
    }

    public boolean isStorage(ResourceKey<Level> dim, BlockPos pos) {
        return storagesIn(dim).contains(pos);
    }

    @Nullable
    public BlockPos nearestStorage(ResourceKey<Level> dim, BlockPos from) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : storagesIn(dim)) {
            double d = p.distSqr(from);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    public void addDeposit(ResourceKey<Level> dim, BlockPos pos) {
        List<BlockPos> list = deposits.computeIfAbsent(dim, k -> new java.util.ArrayList<>());
        BlockPos imm = pos.immutable();
        if (!list.contains(imm)) {
            list.add(imm);
        }
    }

    public void removeDeposit(ResourceKey<Level> dim, BlockPos pos) {
        List<BlockPos> list = deposits.get(dim);
        if (list != null) {
            list.remove(pos.immutable());
        }
    }

    public List<BlockPos> depositsIn(ResourceKey<Level> dim) {
        return deposits.getOrDefault(dim, List.of());
    }

    // --- housing (bed claims, spec 16: settle where there is free housing) ---

    public void claimBed(ResourceKey<Level> dim, BlockPos pos, UUID member) {
        bedClaims.computeIfAbsent(dim, k -> new HashMap<>()).put(pos.immutable(), member);
    }

    public boolean isBedClaimed(ResourceKey<Level> dim, BlockPos pos) {
        return bedClaims.getOrDefault(dim, Map.of()).containsKey(pos.immutable());
    }

    public int claimedBedsIn(ResourceKey<Level> dim) {
        return bedClaims.getOrDefault(dim, Map.of()).size();
    }

    public void releaseBedsOf(UUID member) {
        for (Map<BlockPos, UUID> claims : bedClaims.values()) {
            claims.values().removeIf(member::equals);
        }
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("storages", savePositions(storages));
        tag.put("deposits", savePositions(deposits));
        ListTag beds = new ListTag();
        for (Map.Entry<ResourceKey<Level>, Map<BlockPos, UUID>> e : bedClaims.entrySet()) {
            for (Map.Entry<BlockPos, UUID> c : e.getValue().entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putString("dim", e.getKey().location().toString());
                t.put("pos", LongTag.valueOf(c.getKey().asLong()));
                t.putString("who", c.getValue().toString());
                beds.add(t);
            }
        }
        tag.put("beds", beds);
        return tag;
    }

    private static ListTag savePositions(Map<ResourceKey<Level>, ? extends Iterable<BlockPos>> map) {
        ListTag list = new ListTag();
        for (Map.Entry<ResourceKey<Level>, ? extends Iterable<BlockPos>> e : map.entrySet()) {
            for (BlockPos pos : e.getValue()) {
                CompoundTag t = new CompoundTag();
                t.putString("dim", e.getKey().location().toString());
                t.put("pos", LongTag.valueOf(pos.asLong()));
                list.add(t);
            }
        }
        return list;
    }

    public static FactionWorldData load(CompoundTag tag, HolderLookup.Provider registries) {
        FactionWorldData data = new FactionWorldData();
        loadPositions(tag.getList("storages", Tag.TAG_COMPOUND),
                (dim, pos) -> data.linkStorage(dim, pos));
        ListTag deps = tag.getList("deposits", Tag.TAG_COMPOUND);
        for (int i = 0; i < deps.size(); i++) {
            CompoundTag t = deps.getCompound(i);
            ResourceKey<Level> dim = parseDim(t.getString("dim"));
            if (dim != null) {
                data.addDeposit(dim, BlockPos.of(t.getLong("pos")));
            }
        }
        ListTag beds = tag.getList("beds", Tag.TAG_COMPOUND);
        for (int i = 0; i < beds.size(); i++) {
            CompoundTag t = beds.getCompound(i);
            ResourceKey<Level> dim = parseDim(t.getString("dim"));
            if (dim != null && !t.getString("who").isBlank()) {
                data.claimBed(dim, BlockPos.of(t.getLong("pos")), UUID.fromString(t.getString("who")));
            }
        }
        return data;
    }

    private static void loadPositions(ListTag list, java.util.function.BiConsumer<ResourceKey<Level>, BlockPos> sink) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            ResourceKey<Level> dim = parseDim(t.getString("dim"));
            if (dim != null) {
                sink.accept(dim, BlockPos.of(t.getLong("pos")));
            }
        }
    }

    @Nullable
    private static ResourceKey<Level> parseDim(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.parse(s));
        } catch (Exception ex) {
            return null;
        }
    }
}
