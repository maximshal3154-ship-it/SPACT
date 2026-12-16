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
import java.util.ArrayList;
import java.util.Collections;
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
    private final Map<ResourceKey<Level>, Map<BlockPos, UUID>> businessOwners = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<BlockPos, String>> businessNames = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<BlockPos, String>> structures = new HashMap<>();
    private final Map<String, dev.factions.war.family.Family> families = new HashMap<>();
    private final Map<UUID, String> familyOf = new HashMap<>();
    private final Map<UUID, UUID> partners = new HashMap<>();
    private final List<dev.factions.war.build.ConstructionSite> sites = new ArrayList<>();
    private dev.factions.war.infra.InfrastructureGraph infra =
            new dev.factions.war.infra.InfrastructureGraph();
    private final List<dev.factions.war.infra.District> districts = new ArrayList<>();
    private final List<dev.factions.war.trade.Caravan> caravans = new ArrayList<>();
    private final List<dev.factions.war.military.MilitiaMember> militia = new ArrayList<>();
    private int pendingProducerPay = 0;
    private final dev.factions.war.remote.RemoteLedger remoteLedger =
            new dev.factions.war.remote.RemoteLedger();
    private final dev.factions.war.scout.ScoutIntel scoutIntel =
            new dev.factions.war.scout.ScoutIntel();
    @Nullable
    private net.minecraft.nbt.CompoundTag brainTag = null;
    private final java.util.Deque<String> brainTasks = new java.util.ArrayDeque<>();
    private final List<dev.factions.war.colony.Colony> colonies = new ArrayList<>();
    @Nullable
    private Runnable dirtyHook = null;

    /** Saved neural-network weights of the faction's AI brain, or null to seed a fresh one. */
    @Nullable
    public net.minecraft.nbt.CompoundTag brainTag() {
        return brainTag;
    }

    public void setBrainTag(@Nullable net.minecraft.nbt.CompoundTag tag) {
        this.brainTag = tag == null || tag.isEmpty() ? null : tag.copy();
        setDirtyInternal();
    }

    /** Player-issued tasks the AI brain executes with priority (FIFO). */
    public java.util.List<String> brainTasks() {
        return java.util.List.copyOf(brainTasks);
    }

    public void queueBrainTask(String task) {
        brainTasks.addLast(task);
        setDirtyInternal();
    }

    @Nullable
    public String pollBrainTask() {
        String task = brainTasks.pollFirst();
        if (task != null) {
            setDirtyInternal();
        }
        return task;
    }

    /** Claimed outposts (spec 14.1, user request): production, mining, agricultural, universal. */
    public List<dev.factions.war.colony.Colony> colonies() {
        return java.util.Collections.unmodifiableList(colonies);
    }

    public void addColony(dev.factions.war.colony.Colony colony) {
        colonies.add(colony);
        setDirtyInternal();
    }

    /** Ore deposits known to the faction in a dimension (mining colony anchors). */
    public List<BlockPos> knownDeposits(ResourceKey<Level> dim) {
        return dev.factions.war.faction.FactionWorldData.this.deposits
                .getOrDefault(dim, java.util.List.of());
    }

    /** Merges another faction's world data into this one (union, user request). */
    public void absorbFrom(FactionWorldData other) {
        for (Map.Entry<ResourceKey<Level>, Set<BlockPos>> e : other.storages.entrySet()) {
            storages.computeIfAbsent(e.getKey(), k -> new HashSet<>()).addAll(e.getValue());
        }
        for (Map.Entry<ResourceKey<Level>, List<BlockPos>> e : other.deposits.entrySet()) {
            deposits.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(e.getValue());
        }
        sites.addAll(other.sites);
        colonies.addAll(other.colonies);
        militia.addAll(other.militia);
        setDirtyInternal();
    }

    /** Deferred work while the settlement is unloaded (stage 17, spec 32). */
    public dev.factions.war.scout.ScoutIntel scoutIntel() {
        return scoutIntel;
    }

    public dev.factions.war.remote.RemoteLedger remoteLedger() {
        return remoteLedger;
    }

    /** Set by FactionSaveData so world-data edits mark the parent SavedData dirty. */
    public FactionWorldData withDirtyHook(@Nullable Runnable hook) {
        this.dirtyHook = hook;
        return this;
    }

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

    // --- families (spec 22, 26) ----------------------------------------------

    public dev.factions.war.family.Family family(String id) {
        return families.get(id);
    }

    /** Registers a newborn with an existing family (family object already has the child). */
    public void adoptChild(String familyId, UUID child) {
        familyOf.put(child, familyId);
        setDirtyInternal();
    }

    public java.util.Collection<dev.factions.war.family.Family> families() {
        return Collections.unmodifiableCollection(families.values());
    }

    @Nullable
    public String familyIdOf(UUID member) {
        return familyOf.get(member);
    }

    public boolean isPaired(UUID member) {
        return partners.containsKey(member);
    }

    public boolean isChild(UUID member) {
        for (dev.factions.war.family.Family f : families.values()) {
            if (f.children().contains(member)) {
                return true;
            }
        }
        return false;
    }

    public dev.factions.war.family.Family createFamily(String id, UUID a, UUID b, int targetChildren) {
        dev.factions.war.family.Family f =
                new dev.factions.war.family.Family(id, a, b, targetChildren);
        families.put(id, f);
        familyOf.put(a, id);
        familyOf.put(b, id);
        partners.put(a, b);
        partners.put(b, a);
        setDirtyInternal();
        return f;
    }

    /** Any family of this faction that still wants children. */
    @Nullable
    public dev.factions.war.family.Family familyWithRoom() {
        for (dev.factions.war.family.Family f : families.values()) {
            if (f.hasRoomForChild()) {
                return f;
            }
        }
        return null;
    }

    // --- businesses (spec 9: member-run shops; real chest required) -----------

    public void registerBusiness(ResourceKey<Level> dim, BlockPos pos, UUID owner) {
        businessOwners.computeIfAbsent(dim, k -> new HashMap<>()).put(pos.immutable(), owner);
        setDirtyInternal();
    }

    @Nullable
    public UUID businessOwnerAt(ResourceKey<Level> dim, BlockPos pos) {
        return businessOwners.getOrDefault(dim, Map.of()).get(pos.immutable());
    }

    public int businessCount() {
        return businessOwners.values().stream().mapToInt(Map::size).sum();
    }

    public Map<ResourceKey<Level>, Map<BlockPos, UUID>> businessOwnersByDim() {
        return businessOwners;
    }

    /** Generated shop names (spec 9, 22); internal metadata, not new content. */
    public void setBusinessName(ResourceKey<Level> dim, BlockPos pos, String name) {
        businessNames.computeIfAbsent(dim, k -> new HashMap<>()).put(pos.immutable(), name);
        setDirtyInternal();
    }

    @Nullable
    public String businessNameAt(ResourceKey<Level> dim, BlockPos pos) {
        return businessNames.getOrDefault(dim, Map.of()).get(pos.immutable());
    }

    // --- structure registry (spec 24.1: player-built functional blocks) -------

    public void addStructure(ResourceKey<Level> dim, BlockPos pos, String kind) {
        Map<BlockPos, String> byPos = structures.computeIfAbsent(dim, k -> new HashMap<>());
        String prev = byPos.put(pos.immutable(), kind);
        if (prev == null || !prev.equals(kind)) {
            setDirtyInternal();
        }
    }

    public void removeStructure(ResourceKey<Level> dim, BlockPos pos) {
        Map<BlockPos, String> byPos = structures.get(dim);
        if (byPos != null && byPos.remove(pos.immutable()) != null) {
            setDirtyInternal();
        }
    }

    @Nullable
    public String structureAt(ResourceKey<Level> dim, BlockPos pos) {
        return structures.getOrDefault(dim, Map.of()).get(pos.immutable());
    }

    public Map<ResourceKey<Level>, Map<BlockPos, String>> structuresByDim() {
        return structures;
    }

    public int structureCount() {
        return structures.values().stream().mapToInt(Map::size).sum();
    }

    public Map<ResourceKey<Level>, Map<BlockPos, UUID>> allBedClaims() {
        return bedClaims;
    }

    /** The bed a member claimed as housing, in any dimension. */
    @Nullable
    public Map.Entry<ResourceKey<Level>, BlockPos> bedOf(UUID member) {
        for (Map.Entry<ResourceKey<Level>, Map<BlockPos, UUID>> e : bedClaims.entrySet()) {
            for (Map.Entry<BlockPos, UUID> c : e.getValue().entrySet()) {
                if (c.getValue().equals(member)) {
                    return Map.entry(e.getKey(), c.getKey());
                }
            }
        }
        return null;
    }

    // --- construction sites (spec 11.2) ---------------------------------------

    public void addSite(dev.factions.war.build.ConstructionSite site) {
        sites.add(site);
        setDirtyInternal();
    }

    // --- infrastructure (spec 13.4) --------------------------------------------

    public dev.factions.war.infra.InfrastructureGraph infra() {
        return infra;
    }

    public void addDistrict(dev.factions.war.infra.District district) {
        districts.removeIf(d -> d.type().equals(district.type())
                && d.dim().equals(district.dim())
                && d.center().distSqr(district.center()) < 4);
        districts.add(district);
        setDirtyInternal();
    }

    public List<dev.factions.war.infra.District> districts() {
        return Collections.unmodifiableList(districts);
    }

    public List<dev.factions.war.build.ConstructionSite> sites() {
        return Collections.unmodifiableList(sites);
    }

    public List<dev.factions.war.build.ConstructionSite> activeSites() {
        List<dev.factions.war.build.ConstructionSite> out = new ArrayList<>();
        for (dev.factions.war.build.ConstructionSite s : sites) {
            if (!s.done()) {
                out.add(s);
            }
        }
        return out;
    }

    public int activeSiteCount() {
        int n = 0;
        for (dev.factions.war.build.ConstructionSite s : sites) {
            if (!s.done()) {
                n++;
            }
        }
        return n;
    }

    @Nullable
    public dev.factions.war.build.ConstructionSite activeSiteOfType(
            ResourceKey<Level> dim, String type) {
        for (dev.factions.war.build.ConstructionSite s : activeSites()) {
            if (s.dimension().equals(dim) && s.type().equals(type)) {
                return s;
            }
        }
        return null;
    }

    public boolean hasCompletedSite(ResourceKey<Level> dim, String type) {
        for (dev.factions.war.build.ConstructionSite s : sites) {
            if (s.done() && s.dimension().equals(dim) && s.type().equals(type)) {
                return true;
            }
        }
        return false;
    }

    // --- caravans (spec 10) ----------------------------------------------------

    public void addCaravan(dev.factions.war.trade.Caravan caravan) {
        caravans.removeIf(c -> c.id() == caravan.id());
        caravans.add(caravan);
        setDirtyInternal();
    }

    public void removeCaravan(dev.factions.war.trade.Caravan caravan) {
        if (caravans.remove(caravan)) {
            setDirtyInternal();
        }
    }

    public List<dev.factions.war.trade.Caravan> caravans() {
        return Collections.unmodifiableList(caravans);
    }

    @Nullable
    // --- militia roster (spec 17.1) --------------------------------------------

    public void addMilitia(dev.factions.war.military.MilitiaMember member) {
        militia.removeIf(m -> m.uuid().equals(member.uuid()));
        militia.add(member);
        setDirtyInternal();
    }

    public void removeMilitia(dev.factions.war.military.MilitiaMember member) {
        if (militia.remove(member)) {
            setDirtyInternal();
        }
    }

    @Nullable
    public dev.factions.war.military.MilitiaMember militiaOf(UUID member) {
        for (dev.factions.war.military.MilitiaMember m : militia) {
            if (m.uuid().equals(member)) {
                return m;
            }
        }
        return null;
    }

    public List<dev.factions.war.military.MilitiaMember> militia() {
        return Collections.unmodifiableList(militia);
    }

    public dev.factions.war.trade.Caravan caravanOfCarrier(UUID carrier) {
        for (dev.factions.war.trade.Caravan c : caravans) {
            if (c.carrier().equals(carrier)) {
                return c;
            }
        }
        return null;
    }

    public void touch() {
        setDirtyInternal();
    }

    // --- producer revenue (spec 8.3: farmers earn from sales) -----------------

    public int pendingProducerPay() {
        return pendingProducerPay;
    }

    public void addPendingProducerPay(int amount) {
        if (amount > 0) {
            pendingProducerPay += amount;
            setDirtyInternal();
        }
    }

    public void setPendingProducerPay(int amount) {
        pendingProducerPay = Math.max(0, amount);
        setDirtyInternal();
    }

    private void setDirtyInternal() {
        if (dirtyHook != null) {
            dirtyHook.run();
        }
    }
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
        ListTag fams = new ListTag();
        for (dev.factions.war.family.Family f : families.values()) {
            fams.add(f.save(registries));
        }
        tag.put("families", fams);
        ListTag prts = new ListTag();
        for (Map.Entry<UUID, UUID> e : partners.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putString("who", e.getKey().toString());
            t.putString("with", e.getValue().toString());
            prts.add(t);
        }
        tag.put("partners", prts);
        ListTag biz = new ListTag();
        for (Map.Entry<ResourceKey<Level>, Map<BlockPos, UUID>> e : businessOwners.entrySet()) {
            for (Map.Entry<BlockPos, UUID> c : e.getValue().entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putString("dim", e.getKey().location().toString());
                t.put("pos", LongTag.valueOf(c.getKey().asLong()));
                t.putString("owner", c.getValue().toString());
                String name = businessNames.getOrDefault(e.getKey(), Map.of()).get(c.getKey());
                if (name != null) {
                    t.putString("name", name);
                }
                biz.add(t);
            }
        }
        tag.put("businesses", biz);
        ListTag structs = new ListTag();
        for (Map.Entry<ResourceKey<Level>, Map<BlockPos, String>> e : structures.entrySet()) {
            for (Map.Entry<BlockPos, String> c : e.getValue().entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putString("dim", e.getKey().location().toString());
                t.put("pos", LongTag.valueOf(c.getKey().asLong()));
                t.putString("kind", c.getValue());
                structs.add(t);
            }
        }
        tag.put("structures", structs);
        ListTag siteTags = new ListTag();
        for (dev.factions.war.build.ConstructionSite s : sites) {
            siteTags.add(s.save(registries));
        }
        tag.put("sites", siteTags);
        tag.put("infra", infra.save());
        tag.put("districts", dev.factions.war.infra.District.saveAll(districts));
        ListTag caravanTags = new ListTag();
        for (dev.factions.war.trade.Caravan c : caravans) {
            caravanTags.add(c.save(registries));
        }
        tag.put("caravans", caravanTags);
        ListTag militiaTags = new ListTag();
        for (dev.factions.war.military.MilitiaMember m : militia) {
            militiaTags.add(m.save(new CompoundTag()));
        }
        tag.put("militia", militiaTags);
        tag.putInt("pendingPay", pendingProducerPay);
        tag.put("remote", remoteLedger.save(registries));
        tag.put("intel", scoutIntel.save(registries));
        if (brainTag != null) {
            tag.put("brain", brainTag);
        }
        if (!brainTasks.isEmpty()) {
            net.minecraft.nbt.ListTag tasks = new net.minecraft.nbt.ListTag();
            for (String t : brainTasks) {
                tasks.add(net.minecraft.nbt.StringTag.valueOf(t));
            }
            tag.put("brainTasks", tasks);
        }
        if (!colonies.isEmpty()) {
            net.minecraft.nbt.ListTag colonyTags = new net.minecraft.nbt.ListTag();
            for (dev.factions.war.colony.Colony c : colonies) {
                colonyTags.add(c.save(registries));
            }
            tag.put("colonies", colonyTags);
        }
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
        ListTag fams = tag.getList("families", Tag.TAG_COMPOUND);
        for (int i = 0; i < fams.size(); i++) {
            dev.factions.war.family.Family f =
                    dev.factions.war.family.Family.load(fams.getCompound(i), registries);
            if (f != null) {
                data.families.put(f.id(), f);
                data.familyOf.put(f.partnerA(), f.id());
                data.familyOf.put(f.partnerB(), f.id());
                for (UUID child : f.children()) {
                    data.familyOf.put(child, f.id());
                }
            }
        }
        ListTag prts = tag.getList("partners", Tag.TAG_COMPOUND);
        for (int i = 0; i < prts.size(); i++) {
            CompoundTag t = prts.getCompound(i);
            try {
                data.partners.put(UUID.fromString(t.getString("who")),
                        UUID.fromString(t.getString("with")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        ListTag biz = tag.getList("businesses", Tag.TAG_COMPOUND);
        for (int i = 0; i < biz.size(); i++) {
            CompoundTag t = biz.getCompound(i);
            ResourceKey<Level> dim = parseDim(t.getString("dim"));
            if (dim != null && !t.getString("owner").isBlank()) {
                BlockPos pos = BlockPos.of(t.getLong("pos"));
                data.registerBusiness(dim, pos, UUID.fromString(t.getString("owner")));
                if (!t.getString("name").isBlank()) {
                    data.setBusinessName(dim, pos, t.getString("name"));
                }
            }
        }
        ListTag structs = tag.getList("structures", Tag.TAG_COMPOUND);
        for (int i = 0; i < structs.size(); i++) {
            CompoundTag t = structs.getCompound(i);
            ResourceKey<Level> dim = parseDim(t.getString("dim"));
            if (dim != null && !t.getString("kind").isBlank()) {
                data.addStructure(dim, BlockPos.of(t.getLong("pos")), t.getString("kind"));
            }
        }
        ListTag siteTags = tag.getList("sites", Tag.TAG_COMPOUND);
        for (int i = 0; i < siteTags.size(); i++) {
            dev.factions.war.build.ConstructionSite s =
                    dev.factions.war.build.ConstructionSite.load(siteTags.getCompound(i));
            if (s != null) {
                data.sites.add(s);
            }
        }
        data.infra = dev.factions.war.infra.InfrastructureGraph.load(
                tag.getCompound("infra"));
        data.districts.addAll(dev.factions.war.infra.District.loadAll(
                tag.getList("districts", Tag.TAG_COMPOUND), registries));
        ListTag caravanTags = tag.getList("caravans", Tag.TAG_COMPOUND);
        for (int i = 0; i < caravanTags.size(); i++) {
            dev.factions.war.trade.Caravan c =
                    dev.factions.war.trade.Caravan.load(caravanTags.getCompound(i), registries);
            if (c != null) {
                data.caravans.add(c);
            }
        }
        ListTag militiaTags = tag.getList("militia", Tag.TAG_COMPOUND);
        for (int i = 0; i < militiaTags.size(); i++) {
            dev.factions.war.military.MilitiaMember m =
                    dev.factions.war.military.MilitiaMember.load(militiaTags.getCompound(i));
            if (m != null) {
                data.militia.add(m);
            }
        }
        data.pendingProducerPay = Math.max(0, tag.getInt("pendingPay"));
        if (tag.contains("remote")) {
            data.remoteLedger.copyFrom(dev.factions.war.remote.RemoteLedger.load(tag.getCompound("remote")));
        if (tag.contains("intel")) {
            data.scoutIntel.copyFrom(dev.factions.war.scout.ScoutIntel.load(
                    tag.getCompound("intel"), registries));
        }
        }
        if (tag.contains("brain")) {
            data.brainTag = tag.getCompound("brain").copy();
        }
        ListTag taskTags = tag.getList("brainTasks", Tag.TAG_STRING);
        for (int i = 0; i < taskTags.size(); i++) {
            String t = taskTags.getString(i);
            if (!t.isBlank()) {
                data.brainTasks.addLast(t);
            }
        }
        ListTag colonyTags = tag.getList("colonies", Tag.TAG_COMPOUND);
        for (int i = 0; i < colonyTags.size(); i++) {
            dev.factions.war.colony.Colony c =
                    dev.factions.war.colony.Colony.load(colonyTags.getCompound(i), registries);
            if (c != null) {
                data.colonies.add(c);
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
