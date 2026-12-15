package dev.factions.war.player;

import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.economy.TreasuryManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionId;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.GovernanceMode;
import dev.factions.war.member.FactionMembership;
import dev.factions.war.member.MembershipAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Player kingdom support (spec 23): a player founds a state and becomes its
 * king. The kingdom is a full faction with its own council, economy and
 * army. Governance mode selects how decisions are made, and the king can
 * take real items out of the real treasury container at any time (23.2) —
 * no virtual balance is involved.
 */
public final class PlayerFactionManager {

    private PlayerFactionManager() {
    }

    /**
     * Founds a kingdom at the player's position. Returns null when a faction
     * with the derived id already exists.
     */
    @Nullable
    public static Faction found(MinecraftServer server, ServerPlayer king, String name) {
        FactionSaveData data = FactionManager.data(server);
        String id = uniqueId(data, name);
        if (id == null) {
            return null;
        }
        ServerLevel level = king.serverLevel();
        BlockPos pos = king.blockPosition();
        Faction faction = FactionManager.createFaction(
                server, new FactionId(id), name.trim(), "", 0xCCCCCC,
                king.getUUID(), level.dimension(), pos);
        faction.setPlayerKing(true);
        faction.setGovernanceMode(GovernanceMode.MIXED);
        MembershipAttachments.set(king, new FactionMembership(faction.id().value()));
        data.addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                ChronicleEvent.TYPE_FOUNDING,
                "faction.kingdom_founded",
                List.of(faction.id().value(), king.getUUID().toString()),
                pos.getX() + " " + pos.getY() + " " + pos.getZ()));
        return faction;
    }

    public static void setMode(MinecraftServer server, Faction faction, GovernanceMode mode) {
        faction.setGovernanceMode(mode);
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                TYPE_GOVERNANCE,
                "faction.mode_set",
                List.of(faction.id().value(), mode.name().toLowerCase(Locale.ROOT)),
                ""));
    }

    public static void moveCapital(MinecraftServer server, Faction faction,
                                   ResourceKey<Level> dimension, BlockPos pos) {
        faction.setCapital(dimension, pos);
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                TYPE_GOVERNANCE,
                "faction.capital_moved",
                List.of(faction.id().value()),
                pos.getX() + " " + pos.getY() + " " + pos.getZ()));
    }

    /** Chronicles a king order before it is executed by the target system. */
    public static void chronicleOrder(MinecraftServer server, Faction faction,
                                      String action, String details) {
        FactionManager.data(server).addChronicleEvent(new ChronicleEvent(
                server.overworld().getGameTime(),
                TYPE_GOVERNANCE,
                "faction.king_order",
                List.of(faction.id().value(), action),
                details));
    }

    public static final String TYPE_GOVERNANCE = "governance";

    /** Derives a slug id from the display name; null when it cannot be made. */
    @Nullable
    private static String uniqueId(FactionSaveData data, String name) {
        String slug = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (slug.isBlank()) {
            slug = "state";
        }
        if (slug.length() > 24) {
            slug = slug.substring(0, 24);
        }
        String candidate = slug;
        int n = 2;
        while (data.getFaction(candidate) != null) {
            candidate = slug + "_" + n++;
            if (n > 100) {
                return null;
            }
        }
        return candidate;
    }
}
