package dev.factions.war.faction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A faction as persistent data. No new blocks/items are involved anywhere:
 * capital and treasury are plain world positions, membership is a set of UUIDs
 * that is mirrored onto vanilla entities through a data attachment.
 */
public class Faction {
    public static final String NBT_ID = "id";
    public static final String NBT_NAME = "name";
    public static final String NBT_DESCRIPTION = "desc";
    public static final String NBT_COLOR = "color";
    public static final String NBT_LEADER = "leader";
    public static final String NBT_MEMBERS = "members";
    public static final String NBT_CAPITAL_DIM = "capDim";
    public static final String NBT_CAPITAL_POS = "capPos";
    public static final String NBT_TREASURY_DIM = "treDim";
    public static final String NBT_TREASURY_POS = "trePos";
    public static final String NBT_CREATED = "created";
    public static final String NBT_PLAYER_KING = "playerKing";
    public static final String NBT_MODE = "mode";
    public static final String NBT_DYNASTY = "dynasty";
    public static final String NBT_UNREST_PASSES = "unrestPasses";
    public static final String NBT_CIV_NUMBER = "civNumber";
    public static final String NBT_GRUDGES = "grudges";

    private final FactionId id;
    private String name;
    private String description;
    private int color;

    @Nullable
    private UUID leader;

    private final Set<UUID> members = new HashSet<>();

    @Nullable
    private ResourceKey<Level> capitalDimension;
    @Nullable
    private BlockPos capitalPos;

    @Nullable
    private ResourceKey<Level> treasuryDimension;
    @Nullable
    private BlockPos treasuryPos;

    private long createdAt;

    private boolean playerKing;
    private GovernanceMode governanceMode = GovernanceMode.AUTONOMOUS;
    private String dynasty = "";
    private int unrestPasses;
    private int civNumber;

    /** Offender faction id -> stolen item count; a long memory fuels revenge (user request). */
    private final Map<String, Integer> grudges = new HashMap<>();

    public Faction(FactionId id, String name, String description, int color, long createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "name");
        this.description = description == null ? "" : description;
        this.color = color & 0xFFFFFF;
        this.createdAt = createdAt;
    }

    public FactionId id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        if (name != null && !name.isBlank()) {
            this.name = name.trim();
        }
    }

    public String description() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    public int color() {
        return color;
    }

    public void setColor(int color) {
        this.color = color & 0xFFFFFF;
    }

    @Nullable
    public UUID leader() {
        return leader;
    }

    public void setLeader(@Nullable UUID leader) {
        this.leader = leader;
    }

    public Set<UUID> members() {
        return Collections.unmodifiableSet(members);
    }

    public boolean isMember(UUID uuid) {
        return members.contains(uuid);
    }

    public void addMember(UUID uuid) {
        members.add(uuid);
    }

    public boolean removeMember(UUID uuid) {
        boolean removed = members.remove(uuid);
        if (removed && leader != null && leader.equals(uuid)) {
            leader = null;
        }
        return removed;
    }

    @Nullable
    public ResourceKey<Level> capitalDimension() {
        return capitalDimension;
    }

    @Nullable
    public BlockPos capitalPos() {
        return capitalPos;
    }

    public void setCapital(@Nullable ResourceKey<Level> dimension, @Nullable BlockPos pos) {
        this.capitalDimension = dimension;
        this.capitalPos = pos;
    }

    @Nullable
    public ResourceKey<Level> treasuryDimension() {
        return treasuryDimension;
    }

    @Nullable
    public BlockPos treasuryPos() {
        return treasuryPos;
    }

    public void setTreasury(@Nullable ResourceKey<Level> dimension, @Nullable BlockPos pos) {
        this.treasuryDimension = dimension;
        this.treasuryPos = pos;
    }

    public long createdAt() {
        return createdAt;
    }

    /** True when the leader is a real player who founded this state. */
    public boolean isPlayerKingdom() {
        return playerKing;
    }

    public void setPlayerKing(boolean playerKing) {
        this.playerKing = playerKing;
    }

    public GovernanceMode governanceMode() {
        return governanceMode == null ? GovernanceMode.AUTONOMOUS : governanceMode;
    }

    public void setGovernanceMode(GovernanceMode mode) {
        this.governanceMode = mode == null ? GovernanceMode.AUTONOMOUS : mode;
    }

    /** Ruling family name (spec 26); typically the leader's surname. */
    public String dynasty() {
        return dynasty == null ? "" : dynasty;
    }

    public void setDynasty(String dynasty) {
        this.dynasty = dynasty == null ? "" : dynasty.trim();
    }

    /** Consecutive social passes with unrest above the revolt threshold. */
    public int unrestPasses() {
        return unrestPasses;
    }

    /** Civilizations are numbered in founding order; each also owns a color. */
    public int civNumber() {
        return civNumber;
    }

    public void setCivNumber(int number) {
        this.civNumber = Math.max(0, number);
    }

    public void addGrudge(String offenderId, int stolenItems) {
        if (offenderId == null || offenderId.isBlank() || stolenItems <= 0) {
            return;
        }
        grudges.merge(offenderId, stolenItems, Integer::sum);
    }

    public int grudgeFor(String offenderId) {
        return offenderId == null ? 0 : grudges.getOrDefault(offenderId, 0);
    }

    public Map<String, Integer> grudges() {
        return Map.copyOf(grudges);
    }

    public void clearGrudge(String offenderId) {
        grudges.remove(offenderId);
    }

    public void transferMembersFrom(Faction other) {
        members.addAll(other.members);
        if (leader == null && other.leader != null) {
            leader = other.leader;
        }
    }

    public void setUnrestPasses(int passes) {
        this.unrestPasses = Math.max(0, passes);
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putString(NBT_ID, id.value());
        tag.putString(NBT_NAME, name);
        tag.putString(NBT_DESCRIPTION, description);
        tag.putInt(NBT_COLOR, color);
        if (leader != null) {
            tag.putUUID(NBT_LEADER, leader);
        }
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (UUID m : members) {
            CompoundTag mt = new CompoundTag();
            mt.putUUID("u", m);
            list.add(mt);
        }
        tag.put(NBT_MEMBERS, list);
        if (capitalDimension != null && capitalPos != null) {
            tag.putString(NBT_CAPITAL_DIM, capitalDimension.location().toString());
            tag.putLong(NBT_CAPITAL_POS, capitalPos.asLong());
        }
        if (treasuryDimension != null && treasuryPos != null) {
            tag.putString(NBT_TREASURY_DIM, treasuryDimension.location().toString());
            tag.putLong(NBT_TREASURY_POS, treasuryPos.asLong());
        }
        tag.putLong(NBT_CREATED, createdAt);
        tag.putBoolean(NBT_PLAYER_KING, playerKing);
        tag.putString(NBT_MODE, governanceMode().name());
        if (!dynasty().isEmpty()) {
            tag.putString(NBT_DYNASTY, dynasty);
        }
        tag.putInt(NBT_UNREST_PASSES, unrestPasses);
        tag.putInt(NBT_CIV_NUMBER, civNumber);
        if (!grudges.isEmpty()) {
            CompoundTag g = new CompoundTag();
            for (Map.Entry<String, Integer> e : grudges.entrySet()) {
                g.putInt(e.getKey(), e.getValue());
            }
            tag.put(NBT_GRUDGES, g);
        }
        return tag;
    }

    @Nullable
    public static Faction load(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains(NBT_ID) || !tag.contains(NBT_NAME)) {
            return null;
        }
        try {
            Faction f = new Faction(
                    new FactionId(tag.getString(NBT_ID)),
                    tag.getString(NBT_NAME),
                    tag.contains(NBT_DESCRIPTION) ? tag.getString(NBT_DESCRIPTION) : "",
                    tag.getInt(NBT_COLOR),
                    tag.contains(NBT_CREATED) ? tag.getLong(NBT_CREATED) : 0L);
            f.playerKing = tag.getBoolean(NBT_PLAYER_KING);
            GovernanceMode parsed = GovernanceMode.parse(
                    tag.contains(NBT_MODE) ? tag.getString(NBT_MODE) : null);
            if (parsed != null) {
                f.governanceMode = parsed;
            }
            f.dynasty = tag.contains(NBT_DYNASTY) ? tag.getString(NBT_DYNASTY) : "";
            f.unrestPasses = tag.contains(NBT_UNREST_PASSES) ? tag.getInt(NBT_UNREST_PASSES) : 0;
            f.civNumber = tag.contains(NBT_CIV_NUMBER) ? tag.getInt(NBT_CIV_NUMBER) : 0;
            if (tag.contains(NBT_GRUDGES)) {
                CompoundTag g = tag.getCompound(NBT_GRUDGES);
                for (String key : g.getAllKeys()) {
                    f.grudges.put(key, g.getInt(key));
                }
            }
            if (tag.hasUUID(NBT_LEADER)) {
                f.leader = tag.getUUID(NBT_LEADER);
            }
            if (tag.contains(NBT_MEMBERS)) {
                net.minecraft.nbt.ListTag list = tag.getList(NBT_MEMBERS, CompoundTag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag mt = list.getCompound(i);
                    if (mt.hasUUID("u")) {
                        f.members.add(mt.getUUID("u"));
                    }
                }
            }
            if (tag.contains(NBT_CAPITAL_DIM)) {
                f.capitalDimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString(NBT_CAPITAL_DIM)));
                f.capitalPos = BlockPos.of(tag.getLong(NBT_CAPITAL_POS));
            }
            if (tag.contains(NBT_TREASURY_DIM)) {
                f.treasuryDimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString(NBT_TREASURY_DIM)));
                f.treasuryPos = BlockPos.of(tag.getLong(NBT_TREASURY_POS));
            }
            return f;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
