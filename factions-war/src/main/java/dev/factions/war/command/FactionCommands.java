package dev.factions.war.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.factions.war.chronicle.ChronicleEvent;
import dev.factions.war.economy.Currency;
import dev.factions.war.economy.TreasuryManager;
import dev.factions.war.faction.Faction;
import dev.factions.war.faction.FactionId;
import dev.factions.war.faction.FactionManager;
import dev.factions.war.faction.FactionSaveData;
import dev.factions.war.faction.FactionWorldData;
import dev.factions.war.infra.InfrastructureGraph;
import dev.factions.war.infra.RoadManager;
import dev.factions.war.job.JobType;
import dev.factions.war.member.MemberProfile;
import dev.factions.war.member.MembershipAttachments;
import dev.factions.war.trade.Caravan;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Command surface (spec 37). This core build implements the commands that are
 * fully backed by real data; every subcommand requires permission level 2.
 */
public final class FactionCommands {

    private FactionCommands() {
    }

    public static void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("faction")
                .requires(src -> src.hasPermission(2));

        root.then(Commands.literal("list").executes(FactionCommands::list));
        root.then(Commands.literal("info")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> info(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("create")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(FactionCommands::create))));
        root.then(Commands.literal("recruit")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(FactionCommands::recruit)));
        root.then(Commands.literal("diplomacy")
                .then(Commands.argument("a", StringArgumentType.string())
                        .then(Commands.argument("b", StringArgumentType.string())
                                .executes(ctx -> diplomacy(ctx, StringArgumentType.getString(ctx, "a"), StringArgumentType.getString(ctx, "b"))))));
        root.then(Commands.literal("war")
                .then(Commands.argument("a", StringArgumentType.string())
                        .then(Commands.argument("b", StringArgumentType.string())
                                .executes(ctx -> war(ctx, StringArgumentType.getString(ctx, "a"), StringArgumentType.getString(ctx, "b"))))));
        root.then(Commands.literal("peace")
                .then(Commands.argument("a", StringArgumentType.string())
                        .then(Commands.argument("b", StringArgumentType.string())
                                .executes(ctx -> peace(ctx,
                                        StringArgumentType.getString(ctx, "a"),
                                        StringArgumentType.getString(ctx, "b"))))));
        root.then(Commands.literal("treasury")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> treasuryAudit(ctx, StringArgumentType.getString(ctx, "id")))
                        .then(Commands.literal("link")
                                .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                        .executes(FactionCommands::treasuryLink)))
                        .then(Commands.literal("withdraw")
                                .then(Commands.argument("item", StringArgumentType.string())
                                        .executes(ctx -> treasuryWithdraw(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "item"), 1))
                                        .then(Commands.argument("count", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(ctx -> treasuryWithdraw(ctx,
                                                        StringArgumentType.getString(ctx, "id"),
                                                        StringArgumentType.getString(ctx, "item"),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "count"))))))
                        .then(Commands.literal("deposit")
                                .executes(ctx -> treasuryDeposit(ctx, StringArgumentType.getString(ctx, "id"))))));
        root.then(Commands.literal("storage")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> storage(ctx, StringArgumentType.getString(ctx, "id")))
                        .then(Commands.literal("link")
                                .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                        .executes(FactionCommands::storageLink)))));
        root.then(Commands.literal("jobs")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> jobs(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("setjob")
                .then(Commands.argument("target", net.minecraft.commands.arguments.EntityArgument.entity())
                        .then(Commands.argument("job", StringArgumentType.string())
                                .executes(FactionCommands::setjob))));
        root.then(Commands.literal("npc")
                .then(Commands.argument("target", net.minecraft.commands.arguments.EntityArgument.entity())
                        .executes(FactionCommands::npc)));
        root.then(Commands.literal("chronicle").executes(FactionCommands::chronicle));
        root.then(uiNode());
        root.then(Commands.literal("social")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> social(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("remote")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> remote(ctx, StringArgumentType.getString(ctx, "id")))
                        .then(Commands.literal("deposit")
                                .then(Commands.argument("x", IntegerArgumentType.integer())
                                        .then(Commands.argument("y", IntegerArgumentType.integer())
                                                .then(Commands.argument("z", IntegerArgumentType.integer())
                                                        .executes(ctx -> remoteDeposit(ctx,
                                                                StringArgumentType.getString(ctx, "id"),
                                                                IntegerArgumentType.getInteger(ctx, "x"),
                                                                IntegerArgumentType.getInteger(ctx, "y"),
                                                                IntegerArgumentType.getInteger(ctx, "z")))))))));
        root.then(Commands.literal("families")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> families(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("business")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.literal("register")
                                .then(Commands.argument("owner", net.minecraft.commands.arguments.EntityArgument.entity())
                                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                                .executes(ctx -> businessRegister(ctx,
                                                        StringArgumentType.getString(ctx, "id"))))))
                        .then(Commands.literal("list")
                                .executes(ctx -> businessList(ctx, StringArgumentType.getString(ctx, "id"))))));
        root.then(Commands.literal("economy")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> economy(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("build")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.argument("type", StringArgumentType.string())
                                .executes(ctx -> build(ctx,
                                        StringArgumentType.getString(ctx, "id"),
                                        StringArgumentType.getString(ctx, "type"))))));
        root.then(Commands.literal("buildings")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> buildings(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("styles")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> styles(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(taskNode());
        root.then(brainNode());
        root.then(colonyNode());
        root.then(Commands.literal("debug").executes(FactionCommands::debug));
        root.then(Commands.literal("infra")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> infraShow(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(roadNode());
        root.then(districtNode());
        root.then(Commands.literal("structures")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> structures(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("caravan")
                .then(Commands.literal("list")
                        .then(Commands.argument("id", StringArgumentType.string())
                                .executes(ctx -> caravanList(ctx, StringArgumentType.getString(ctx, "id"))))));
        root.then(Commands.literal("relations")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> relations(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("militia")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> militiaList(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("mobilize")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> mobilize(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("demobilize")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> demobilize(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("army")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> army(ctx, StringArgumentType.getString(ctx, "id")))));
        root.then(Commands.literal("found")
                .then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(FactionCommands::found)));
        root.then(Commands.literal("mode")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.argument("mode", StringArgumentType.string())
                                .executes(ctx -> mode(ctx,
                                        StringArgumentType.getString(ctx, "id"),
                                        StringArgumentType.getString(ctx, "mode"))))));
        root.then(Commands.literal("capital")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.literal("set")
                                .executes(ctx -> capitalSet(ctx, StringArgumentType.getString(ctx, "id"))))));
        root.then(orderNode());

        dispatcher.register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> roadNode() {
        LiteralArgumentBuilder<CommandSourceStack> build = Commands.literal("build")
                .then(Commands.argument("from", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                        .then(Commands.argument("to", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .executes(ctx -> roadBuild(ctx,
                                        StringArgumentType.getString(ctx, "id"),
                                        InfrastructureGraph.Tier.TRAIL))
                                .then(Commands.argument("tier", StringArgumentType.string())
                                        .executes(ctx -> roadBuild(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                InfrastructureGraph.Tier.parse(
                                                        StringArgumentType.getString(ctx, "tier")))))));
        LiteralArgumentBuilder<CommandSourceStack> remove = Commands.literal("remove")
                .then(Commands.argument("index", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                        .executes(ctx -> roadRemove(ctx,
                                StringArgumentType.getString(ctx, "id"),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "index"))));
        return Commands.literal("road")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(build)
                        .then(remove));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> districtNode() {
        LiteralArgumentBuilder<CommandSourceStack> set = Commands.literal("set")
                .then(Commands.argument("type", StringArgumentType.string())
                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .then(Commands.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                        .executes(ctx -> districtSet(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "type"))))));
        LiteralArgumentBuilder<CommandSourceStack> list = Commands.literal("list")
                .executes(ctx -> districtList(ctx, StringArgumentType.getString(ctx, "id")));
        return Commands.literal("district")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(set)
                        .then(list));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> orderNode() {
        return Commands.literal("order")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.literal("build")
                                .then(Commands.argument("type", StringArgumentType.string())
                                        .executes(ctx -> orderBuild(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "type")))))
                        .then(Commands.literal("war")
                                .then(Commands.argument("other", StringArgumentType.string())
                                        .executes(ctx -> orderDiplomacy(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "other"), true))))
                        .then(Commands.literal("peace")
                                .then(Commands.argument("other", StringArgumentType.string())
                                        .executes(ctx -> orderDiplomacy(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "other"), false))))
                        .then(Commands.literal("mobilize")
                                .executes(ctx -> orderMobilize(ctx, StringArgumentType.getString(ctx, "id"), true)))
                        .then(Commands.literal("demobilize")
                                .executes(ctx -> orderMobilize(ctx, StringArgumentType.getString(ctx, "id"), false))));
    }

    // --- helpers ------------------------------------------------------------

    /**
     * King authority check (spec 23): in a player kingdom only the king
     * himself may withdraw from the treasury, move the capital or change
     * governance. The console keeps full admin access.
     */
    private static boolean requireKing(CommandContext<CommandSourceStack> ctx, Faction f) {
        if (!f.isPlayerKingdom()) {
            return true;
        }
        ServerPlayer player;
        try {
            player = ctx.getSource().getPlayerOrException();
        } catch (CommandSyntaxException e) {
            return true;
        }
        if (f.leader() != null && !f.leader().equals(player.getUUID())) {
            ctx.getSource().sendFailure(Component.translatable("commands.factionswar.king_only"));
            return false;
        }
        return true;
    }

    private static Faction requireFaction(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = FactionManager.data(ctx.getSource().getServer()).getFaction(id);
        if (f == null) {
            ctx.getSource().sendFailure(Component.translatable("commands.factionswar.not_found", id));
        }
        return f;
    }

    private static boolean requireFactions(CommandContext<CommandSourceStack> ctx, String a, String b) {
        return requireFaction(ctx, a) != null && requireFaction(ctx, b) != null;
    }

    // --- subcommands --------------------------------------------------------

    private static int structures(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionWorldData worldData = FactionManager.data(src.getServer())
                .getOrCreateWorldData(id);
        Map<String, Integer> counts = new java.util.TreeMap<>();
        for (Map<BlockPos, String> byPos : worldData.structuresByDim().values()) {
            for (String kind : byPos.values()) {
                counts.merge(kind, 1, Integer::sum);
            }
        }
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.structures.header", f.name(), worldData.structureCount()), false);
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.structures.entry", e.getKey(), e.getValue()), false);
        }
        return worldData.structureCount();
    }

    private static int caravanList(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionWorldData worldData = FactionManager.data(src.getServer())
                .getOrCreateWorldData(id);
        java.util.List<Caravan> caravans = worldData.caravans();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.caravan.header", f.name(), caravans.size()), false);
        for (Caravan c : caravans) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.caravan.entry",
                    c.id(), c.fromFaction(), c.toFaction(), c.item(), c.count(),
                    c.state().name().toLowerCase(), c.delivered(), c.paidMinor()), false);
        }
        return caravans.size();
    }

    private static int relations(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        java.util.Map<String, Integer> rels = FactionManager.data(src.getServer())
                .diplomacy().relationsOf(id);
        java.util.List<String> others = new java.util.ArrayList<>(rels.keySet());
        java.util.Collections.sort(others);
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.relations.header", f.name(), others.size()), false);
        for (String other : others) {
            int rel = rels.get(other);
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.relations.entry", other, rel,
                    dev.factions.war.diplomacy.DiplomacyState.of(rel).name()), false);
        }
        return others.size();
    }

    private static int militiaList(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        java.util.List<dev.factions.war.military.MilitiaMember> roster = FactionManager.data(src.getServer())
                .getOrCreateWorldData(id).militia();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.militia.header", f.name(), roster.size()), false);
        for (dev.factions.war.military.MilitiaMember m : roster) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.militia.entry",
                    m.uuid().toString().substring(0, 8), m.priorProfession(), m.klass()), false);
        }
        return roster.size();
    }

    private static int mobilize(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        int size = dev.factions.war.military.MobilizationManager.mobilizeOnce(
                ctx.getSource().getServer(), f);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.mobilized", f.name(), size), true);
        return 1;
    }

    private static int demobilize(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        int size = dev.factions.war.military.MobilizationManager.demobilize(
                ctx.getSource().getServer(), f);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.demobilized", f.name(), size), true);
        return 1;
    }

    private static int army(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        java.util.List<dev.factions.war.military.MilitiaMember> roster = FactionManager.data(src.getServer())
                .getOrCreateWorldData(id).militia();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.army.header", f.name(), roster.size()), false);
        for (dev.factions.war.military.MilitiaMember m : roster) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.militia.entry",
                    m.uuid().toString().substring(0, 8), m.priorProfession(), m.klass()), false);
        }
        dev.factions.war.military.BattleManager.BattleView view =
                dev.factions.war.military.BattleManager.battleOf(id);
        if (view == null) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.army.nobattle"), false);
        } else {
            dev.factions.war.military.Battle b = view.battle();
            int alive = view.firstSide() ? b.aliveA() : b.aliveB();
            int casualties = view.firstSide() ? b.casualtiesA() : b.casualtiesB();
            int morale = view.firstSide() ? b.moraleA() : b.moraleB();
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.army.battle", view.opponent(), alive, casualties, morale), false);
        }
        return roster.size();
    }

    private static int infraShow(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        InfrastructureGraph graph = FactionManager.data(src.getServer())
                .getOrCreateWorldData(id).infra();
        var nodes = graph.nodes();
        var edges = graph.edges();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.infra.header", f.name(), nodes.size(), edges.size()), false);
        for (InfrastructureGraph.Node node : nodes) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.infra.node", node.id(), node.kind(),
                    node.pos().toShortString()), false);
        }
        for (int i = 0; i < edges.size(); i++) {
            final int idx = i;
            InfrastructureGraph.Edge e = edges.get(i);
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.infra.edge", idx, e.from(), e.to(),
                    e.tier().name(), e.builtIndex(), e.length(),
                    e.condition(), e.load()), false);
        }
        return edges.size();
    }

    private static int roadBuild(CommandContext<CommandSourceStack> ctx, String id,
                                 @javax.annotation.Nullable InfrastructureGraph.Tier tier)
            throws CommandSyntaxException {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        if (tier == null) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.road.bad_tier"));
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        BlockPos from = net.minecraft.commands.arguments.coordinates.BlockPosArgument
                .getLoadedBlockPos(ctx, "from");
        BlockPos to = net.minecraft.commands.arguments.coordinates.BlockPosArgument
                .getLoadedBlockPos(ctx, "to");
        FactionWorldData worldData = FactionManager.data(src.getServer())
                .getOrCreateWorldData(id);
        String result = RoadManager.planRoad(src.getServer(), f, worldData, level, from, to, tier);
        if (RoadManager.STARTED.equals(result)) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.road.planned", f.name(), tier.name()), true);
            return 1;
        }
        src.sendFailure(Component.translatable("commands.factionswar.road." + result));
        return 0;
    }

    private static int roadRemove(CommandContext<CommandSourceStack> ctx, String id, int index) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        FactionManager.data(ctx.getSource().getServer()).getOrCreateWorldData(id)
                .infra().removeEdge(index);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.road.removed", index), true);
        return 1;
    }

    private static int districtSet(CommandContext<CommandSourceStack> ctx, String id, String type)
            throws CommandSyntaxException {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        if (!dev.factions.war.infra.District.TYPES.contains(type)) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.district.bad_type", String.join(", ",
                            dev.factions.war.infra.District.TYPES)));
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument
                .getLoadedBlockPos(ctx, "pos");
        int radius = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "radius");
        FactionManager.data(ctx.getSource().getServer()).getOrCreateWorldData(id)
                .addDistrict(new dev.factions.war.infra.District(type, level.dimension(), pos, radius));
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.district.set", type, pos.toShortString(), radius), true);
        return 1;
    }

    private static int districtList(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        var districts = FactionManager.data(ctx.getSource().getServer())
                .getOrCreateWorldData(id).districts();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.district.header", districts.size()), false);
        for (var d : districts) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.district.entry", d.type(),
                    d.dim().location(), d.center().toShortString(), d.radius()), false);
        }
        return districts.size();
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        Map<String, Faction> factions = FactionManager.data(ctx.getSource().getServer()).factions();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.list.header", factions.size()), false);
        for (Faction f : factions.values()) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.list.entry",
                    f.id().value(), f.name(), f.members().size()), false);
        }
        return factions.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        BlockPos cap = f.capitalPos();
        BlockPos tre = f.treasuryPos();
        src.sendSuccess(() -> Component.translatable("commands.factionswar.info.header",
                f.name(), f.id().value()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.info.members",
                f.members().size()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.info.leader",
                f.leader() == null ? "—" : f.leader().toString()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.info.mode",
                f.governanceMode().name().toLowerCase(), f.isPlayerKingdom()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.info.capital",
                cap == null ? "—" : cap.toShortString()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.info.treasury",
                tre == null ? "—" : tre.toShortString()), false);
        Map<String, Integer> rel = FactionManager.data(src.getServer())
                .diplomacy().relationsOf(f.id().value());
        for (Map.Entry<String, Integer> e : rel.entrySet()) {
            src.sendSuccess(() -> Component.translatable("commands.factionswar.info.relation",
                    e.getKey(), e.getValue(),
                    dev.factions.war.diplomacy.DiplomacyState.of(e.getValue()).name()), false);
        }
        return f.members().size();
    }

    private static int create(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String id = StringArgumentType.getString(ctx, "id");
        String name = StringArgumentType.getString(ctx, "name");
        CommandSourceStack src = ctx.getSource();
        try {
            FactionId fid = new FactionId(id);
            if (FactionManager.data(src.getServer()).getFaction(fid.value()) != null) {
                src.sendFailure(Component.translatable("commands.factionswar.exists", fid.value()));
                return 0;
            }
            ServerPlayer player = null;
            try {
                player = src.getPlayerOrException();
            } catch (CommandSyntaxException ignored) {
                // Console-created faction: no leader and no capital position.
            }
            ServerLevel level = src.getLevel();
            Faction faction = FactionManager.createFaction(src.getServer(), fid, name, "", 0xCCCCCC,
                    player == null ? null : player.getUUID(),
                    player == null ? null : level.dimension(),
                    player == null ? null : player.blockPosition());
            if (player != null) {
                MembershipAttachments.set(player,
                        new dev.factions.war.member.FactionMembership(faction.id().value()));
            }
            final boolean consoleCreated = player == null;
            src.sendSuccess(() -> consoleCreated
                    ? Component.translatable("commands.factionswar.created_console",
                            faction.name(), faction.id().value())
                    : Component.translatable("commands.factionswar.created",
                            faction.name(), faction.id().value()), true);
            return 1;
        } catch (IllegalArgumentException ex) {
            src.sendFailure(Component.translatable("commands.factionswar.bad_id", ex.getMessage()));
            return 0;
        }
    }

    private static int recruit(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        BlockPos center = BlockPos.containing(src.getPosition());
        List<Entity> nearby = level.getEntitiesOfClass(Entity.class,
                new AABB(center).inflate(16.0),
                e -> e instanceof net.minecraft.world.entity.LivingEntity le
                        && le.isAlive()
                        && !(le instanceof ServerPlayer));
        int count = 0;
        for (Entity e : nearby) {
            if (e instanceof net.minecraft.world.entity.LivingEntity le) {
                MembershipAttachments.set(le, new dev.factions.war.member.FactionMembership(f.id().value()));
                FactionManager.joinFaction(src.getServer(), f, le.getUUID(), null);
                dev.factions.war.sim.BrainManager.ensureRegistered(le);
                count++;
            }
        }
        final int n = count;
        src.sendSuccess(() -> Component.translatable("commands.factionswar.recruited", n, f.name()), true);
        return n;
    }

    private static int diplomacy(CommandContext<CommandSourceStack> ctx, String a, String b) {
        if (!requireFactions(ctx, a, b)) {
            return 0;
        }
        int rel = FactionManager.data(ctx.getSource().getServer()).diplomacy().relation(a, b);
        dev.factions.war.diplomacy.DiplomacyState state =
                dev.factions.war.diplomacy.DiplomacyState.of(rel);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.diplomacy", a, b, rel, state.name()), false);
        return rel;
    }

    private static int war(CommandContext<CommandSourceStack> ctx, String a, String b) {
        if (!requireFactions(ctx, a, b) || a.equals(b)) {
            return 0;
        }
        FactionManager.declareWar(ctx.getSource().getServer(),
                FactionManager.data(ctx.getSource().getServer()).getFaction(a),
                FactionManager.data(ctx.getSource().getServer()).getFaction(b));
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.war", a, b), true);
        return 1;
    }

    private static int peace(CommandContext<CommandSourceStack> ctx, String a, String b) {
        if (!requireFactions(ctx, a, b) || a.equals(b)) {
            return 0;
        }
        FactionManager.makePeace(ctx.getSource().getServer(),
                FactionManager.data(ctx.getSource().getServer()).getFaction(a),
                FactionManager.data(ctx.getSource().getServer()).getFaction(b));
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.peace", a, b), true);
        return 1;
    }

    private static int treasuryLink(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String id = StringArgumentType.getString(ctx, "id");
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        boolean ok = TreasuryManager.link(ctx.getSource().getServer(), f, level.dimension(), pos);
        if (ok) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.treasury.linked", f.name(), pos.toShortString()), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("commands.factionswar.treasury.not_container"));
        return 0;
    }

    private static int found(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "name").trim();
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.translatable("commands.factionswar.found.player_required"));
            return 0;
        }
        if (name.isBlank()) {
            src.sendFailure(Component.translatable("commands.factionswar.bad_id", name));
            return 0;
        }
        Faction faction = dev.factions.war.player.PlayerFactionManager.found(
                src.getServer(), player, name);
        if (faction == null) {
            src.sendFailure(Component.translatable("commands.factionswar.found.failed", name));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable("commands.factionswar.found.done",
                faction.name(), faction.id().value()), true);
        return 1;
    }

    private static int mode(CommandContext<CommandSourceStack> ctx, String id, String modeName) {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        dev.factions.war.faction.GovernanceMode mode =
                dev.factions.war.faction.GovernanceMode.parse(modeName);
        if (mode == null) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.mode.invalid", modeName));
            return 0;
        }
        dev.factions.war.player.PlayerFactionManager.setMode(
                ctx.getSource().getServer(), f, mode);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.mode.set", f.name(), mode.name().toLowerCase()), true);
        return 1;
    }

    private static int capitalSet(CommandContext<CommandSourceStack> ctx, String id)
            throws CommandSyntaxException {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.translatable("commands.factionswar.found.player_required"));
            return 0;
        }
        BlockPos pos = player.blockPosition();
        dev.factions.war.player.PlayerFactionManager.moveCapital(
                src.getServer(), f, player.serverLevel().dimension(), pos);
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.capital.set", f.name(), pos.toShortString()), true);
        return 1;
    }

    private static int treasuryWithdraw(CommandContext<CommandSourceStack> ctx,
                                        String id, String item, int count)
            throws CommandSyntaxException {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.translatable("commands.factionswar.found.player_required"));
            return 0;
        }
        String itemId = item.contains(":") ? item : "minecraft:" + item;
        int moved = TreasuryManager.withdraw(src.getServer(), f, itemId, count, player);
        if (moved < 0) {
            src.sendFailure(Component.translatable("commands.factionswar.treasury.unavailable"));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.treasury.withdrawn", moved, itemId), true);
        return moved;
    }

    private static int treasuryDeposit(CommandContext<CommandSourceStack> ctx, String id)
            throws CommandSyntaxException {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.translatable("commands.factionswar.found.player_required"));
            return 0;
        }
        int deposited = TreasuryManager.deposit(src.getServer(), f, player);
        if (deposited < 0) {
            src.sendFailure(Component.translatable("commands.factionswar.treasury.unavailable"));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.treasury.deposited", deposited), true);
        return deposited;
    }

    private static int orderBuild(CommandContext<CommandSourceStack> ctx, String id, String type) {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        dev.factions.war.player.PlayerFactionManager.chronicleOrder(
                src.getServer(), f, "build", type);
        String result = dev.factions.war.build.ConstructionManager.startProject(
                src.getServer(), f, FactionManager.data(src.getServer()).getOrCreateWorldData(id), type);
        if (dev.factions.war.build.ConstructionManager.STARTED.equals(result)) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.order.build", f.name(), type), true);
            return 1;
        }
        src.sendFailure(Component.translatable("commands.factionswar.build." + result, type));
        return 0;
    }

    private static int orderDiplomacy(CommandContext<CommandSourceStack> ctx,
                                      String id, String other, boolean war) {
        Faction f = requireFaction(ctx, id);
        Faction target = requireFaction(ctx, other);
        if (f == null || target == null || !requireKing(ctx, f)) {
            return 0;
        }
        if (f.id().value().equals(target.id().value())) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.order.self"));
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        if (war) {
            dev.factions.war.player.PlayerFactionManager.chronicleOrder(
                    src.getServer(), f, "war", other);
            dev.factions.war.diplomacy.DiplomacyOps.set(FactionManager.data(src.getServer()),
                    id, other, -100, src.getServer().overworld().getGameTime());
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.order.war", f.name(), target.name()), true);
        } else {
            dev.factions.war.player.PlayerFactionManager.chronicleOrder(
                    src.getServer(), f, "peace", other);
            dev.factions.war.diplomacy.DiplomacyOps.set(FactionManager.data(src.getServer()),
                    id, other, 0, src.getServer().overworld().getGameTime());
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.order.peace", f.name(), target.name()), true);
        }
        return 1;
    }

    private static int orderMobilize(CommandContext<CommandSourceStack> ctx, String id, boolean mobilize) {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        dev.factions.war.player.PlayerFactionManager.chronicleOrder(
                src.getServer(), f, mobilize ? "mobilize" : "demobilize", "");
        if (mobilize) {
            int size = dev.factions.war.military.MobilizationManager.mobilizeOnce(src.getServer(), f);
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.mobilized", f.name(), size), true);
        } else {
            int size = dev.factions.war.military.MobilizationManager.demobilize(src.getServer(), f);
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.demobilized", f.name(), size), true);
        }
        return 1;
    }

    private static int treasuryAudit(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        TreasuryManager.Report report = TreasuryManager.audit(ctx.getSource().getServer(), f);
        if (report == null) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.treasury.unavailable"));
            return 0;
        }
        if (report.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.treasury.empty"), false);
            return 0;
        }
        for (Map.Entry<Currency, Integer> e : report.itemCounts.entrySet()) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.treasury.entry",
                    e.getKey().itemId(), e.getValue()), false);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.treasury.totals",
                report.totalGoldMinor, report.totalIronMinor, report.diamonds), false);
        return report.itemCounts.size();
    }

    private static int storage(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionSaveData data = FactionManager.data(src.getServer());
        dev.factions.war.faction.FactionWorldData worldData = data.getOrCreateWorldData(f.id().value());
        int linked = worldData.storagesIn(src.getLevel().dimension()).size();
        src.sendSuccess(() -> Component.translatable("commands.factionswar.storage.header",
                f.name(), linked), false);
        java.util.Map<String, Integer> counts = dev.factions.war.economy.StorageManager.countItems(
                src.getServer(), worldData);
        for (java.util.Map.Entry<String, Integer> e : counts.entrySet()) {
            src.sendSuccess(() -> Component.translatable("commands.factionswar.jobs.member",
                    e.getKey(), e.getValue()), false);
        }
        return counts.size();
    }

    private static int npc(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Entity target = net.minecraft.commands.arguments.EntityArgument.getEntity(ctx, "target");
        CommandSourceStack src = ctx.getSource();
        dev.factions.war.sim.NpcBrain brain = dev.factions.war.sim.BrainManager.brainOf(target.getUUID());
        src.sendSuccess(() -> Component.translatable("commands.factionswar.npc.registered",
                brain != null), false);
        if (brain == null) {
            return 0;
        }
        dev.factions.war.work.WorkSession session = brain.session();
        dev.factions.war.faction.FactionSaveData cmdData = FactionManager.data(src.getServer());
        MemberProfile cmdProfile = cmdData.getProfile(target.getUUID());
        src.sendSuccess(() -> Component.translatable("commands.factionswar.npc.name",
                cmdProfile == null || cmdProfile.name().isBlank()
                        ? shortId(target.getUUID()) : cmdProfile.name()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.npc.state",
                brain.sessionJobDebug(), brain.foodNeed(), brain.carried().size(),
                session == null ? "-" : session.phaseDebug()
                        + (session.targetDebug() == null ? "" : " @ " + session.targetDebug().toShortString())), false);
        java.util.Map<String, Integer> carried = new java.util.LinkedHashMap<>();
        for (net.minecraft.world.item.ItemStack s : brain.carried()) {
            if (!s.isEmpty()) {
                carried.merge(dev.factions.war.sim.NpcBrain.itemIdOf(s), s.getCount(), Integer::sum);
            }
        }
        src.sendSuccess(() -> Component.literal("carried: " + carried), false);
        return 1;
    }

    private static int storageLink(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String id = StringArgumentType.getString(ctx, "id");
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        boolean ok = dev.factions.war.economy.StorageManager.link(
                ctx.getSource().getServer(), f, level.dimension(), pos);
        if (ok) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.storage.linked", f.name(), pos.toShortString()), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("commands.factionswar.treasury.not_container"));
        return 0;
    }

    private static int jobs(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionSaveData data = FactionManager.data(src.getServer());
        dev.factions.war.faction.FactionWorldData worldData = data.getOrCreateWorldData(f.id().value());
        Map<String, Integer> counts = dev.factions.war.economy.StorageManager.countItems(
                src.getServer(), worldData);
        final int food = dev.factions.war.job.VacancyModel.FOOD_ITEMS.stream()
                .mapToInt(item -> counts.getOrDefault(item, 0)).sum();
        src.sendSuccess(() -> Component.translatable("commands.factionswar.jobs.food", food), false);
        final int shown = (int) f.members().stream().map(member -> {
            MemberProfile profile = data.getProfile(member);
            String profession = profile == null ? "unassigned" : profile.profession();
            String name = profile == null || profile.name().isBlank()
                    ? shortId(member) : profile.name();
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.jobs.member", name, profession), false);
            return member;
        }).count();
        return shown;
    }

    private static int setjob(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Entity target = net.minecraft.commands.arguments.EntityArgument.getEntity(ctx, "target");
        JobType job = JobType.parse(StringArgumentType.getString(ctx, "job"));
        CommandSourceStack src = ctx.getSource();
        FactionSaveData data = FactionManager.data(src.getServer());
        dev.factions.war.member.FactionMembership membership = MembershipAttachments.get(target);
        if (!membership.present()) {
            src.sendFailure(Component.translatable("commands.factionswar.setjob.no_membership"));
            return 0;
        }
        MemberProfile profile = data.getOrCreateProfile(target.getUUID(), membership.factionId(),
                src.getServer().overworld().getGameTime());
        profile.setProfession(job.id());
        data.putProfile(target.getUUID(), profile);
        if (target instanceof net.minecraft.world.entity.LivingEntity le) {
            dev.factions.war.sim.BrainManager.ensureRegistered(le);
        }
        final String factionId = membership.factionId();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.setjob.done", factionId, job.id()), true);
        return 1;
    }

    private static int social(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        FactionSaveData data = FactionManager.data(ctx.getSource().getServer());
        List<Integer> loyalties = new java.util.ArrayList<>();
        List<Map.Entry<UUID, MemberProfile>> members = new java.util.ArrayList<>();
        for (UUID member : f.members()) {
            MemberProfile profile = data.getOrCreateProfile(member, id, 0L);
            loyalties.add(profile.loyalty());
            members.add(Map.entry(member, profile));
        }
        members.sort((x, y) -> Integer.compare(x.getValue().loyalty(), y.getValue().loyalty()));
        int unrest = dev.factions.war.social.UnrestPolicy.unrest(loyalties);
        int avg = loyalties.isEmpty() ? 100 : loyalties.stream().mapToInt(Integer::intValue).sum() / loyalties.size();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.social.header",
                f.name(), unrest, avg, f.unrestPasses()), false);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.social.dynasty",
                f.dynasty().isEmpty() ? "-" : f.dynasty(),
                f.leader() == null ? "-" : memberName(data, f.leader())), false);
        for (Map.Entry<UUID, MemberProfile> e : members) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.social.entry",
                    memberName(data, e.getKey()), e.getValue().loyalty(),
                    e.getValue().profession()), false);
        }
        return members.size();
    }

    private static int remote(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        FactionWorldData worldData = FactionManager.data(ctx.getSource().getServer())
                .getWorldData(id);
        if (worldData == null) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.remote.none"), false);
            return 0;
        }
        dev.factions.war.remote.RemoteLedger ledger = worldData.remoteLedger();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.remote.header",
                ledger.pendingFoodUnits(), ledger.pendingOre().size()), false);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.remote.tools",
                ledger.pickaxes(), ledger.toolWear(),
                ledger.toolBudgetBlocks(dev.factions.war.config.FactionsWarConfig.REMOTE_TOOL_USES.get())), false);
        return 1;
    }

    /** Debug/admin: registers an existing real ore block as a known deposit (spec 7.3). */
    private static int remoteDeposit(CommandContext<CommandSourceStack> ctx, String id,
                                     int x, int y, int z) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        BlockPos pos = new BlockPos(x, y, z);
        if (!level.isLoaded(pos)) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.remote.deposit_unloaded"));
            return 0;
        }
        String blockId = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(level.getBlockState(pos).getBlock()).toString();
        if (!dev.factions.war.remote.OreDrops.isOre(blockId)) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.remote.deposit_not_ore", blockId));
            return 0;
        }
        FactionManager.data(ctx.getSource().getServer())
                .getOrCreateWorldData(id).addDeposit(level.dimension(), pos);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.remote.deposit_done", blockId, pos.toShortString()), true);
        return 1;
    }

    private static int families(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        dev.factions.war.faction.FactionWorldData worldData = FactionManager.data(
                ctx.getSource().getServer()).getOrCreateWorldData(id);
        var fams = worldData.families();
        final int n = fams.size();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.families.header", n), false);
        dev.factions.war.faction.FactionSaveData fData = FactionManager.data(
                ctx.getSource().getServer());
        for (dev.factions.war.family.Family fam : fams) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.families.entry",
                    fam.id(),
                    memberName(fData, fam.partnerA()), memberName(fData, fam.partnerB()),
                    fam.children().size(), fam.targetChildren()), false);
        }
        return n;
    }

    private static String memberName(dev.factions.war.faction.FactionSaveData data, UUID member) {
        MemberProfile profile = data.getProfile(member);
        return profile == null || profile.name().isBlank() ? shortId(member) : profile.name();
    }

    private static String shortId(java.util.UUID uuid) {
        return uuid.toString().substring(0, 8);
    }

    private static int businessRegister(CommandContext<CommandSourceStack> ctx, String id)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        net.minecraft.world.entity.Entity owner =
                net.minecraft.commands.arguments.EntityArgument.getEntity(ctx, "owner");
        net.minecraft.core.BlockPos pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(
                ctx, "pos");
        if (!(level.getBlockEntity(pos) instanceof net.minecraft.world.Container)) {
            src.sendFailure(Component.translatable("commands.factionswar.business.no_container"));
            return 0;
        }
        dev.factions.war.faction.FactionWorldData worldData = FactionManager.data(
                src.getServer()).getOrCreateWorldData(id);
        String shopName = dev.factions.war.economy.BusinessNames.forShop(
                owner.getUUID(), pos.getX(), pos.getY(), pos.getZ());
        worldData.registerBusiness(level.dimension(), pos, owner.getUUID());
        worldData.setBusinessName(level.dimension(), pos, shopName);
        FactionManager.data(src.getServer()).addChronicleEvent(
                new dev.factions.war.chronicle.ChronicleEvent(
                        src.getServer().overworld().getGameTime(),
                        dev.factions.war.chronicle.ChronicleEvent.TYPE_BUSINESS,
                        "faction.business_founded",
                        java.util.List.of(id, owner.getUUID().toString()),
                        pos.getX() + " " + pos.getY() + " " + pos.getZ()));
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.business.registered",
                shopName, memberName(FactionManager.data(src.getServer()), owner.getUUID()),
                pos.getX(), pos.getY(), pos.getZ()), true);
        return 1;
    }

    private static int businessList(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        dev.factions.war.faction.FactionWorldData worldData = FactionManager.data(
                ctx.getSource().getServer()).getOrCreateWorldData(id);
        dev.factions.war.faction.FactionSaveData fData = FactionManager.data(
                ctx.getSource().getServer());
        int n = 0;
        for (var dimEntry : worldData.businessOwnersByDim().entrySet()) {
            for (var shop : dimEntry.getValue().entrySet()) {
                n++;
                var pos = shop.getKey();
                String shopName = worldData.businessNameAt(dimEntry.getKey(), pos);
                String finalName = shopName == null ? "-" : shopName;
                String ownerName = memberName(fData, shop.getValue());
                ctx.getSource().sendSuccess(() -> Component.translatable(
                        "commands.factionswar.business.entry",
                        finalName, ownerName, pos.getX(), pos.getY(), pos.getZ()), false);
            }
        }
        final int count = n;
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.business.header", count), false);
        return count;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> uiNode() {
        LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal("ui");
        node.then(Commands.literal("chronicle").executes(ctx -> uiScreen(ctx, "chronicle", null)));
        node.then(Commands.literal("diplomacy").executes(ctx -> uiScreen(ctx, "diplomacy", null)));
        node.then(Commands.literal("map").executes(ctx -> uiScreen(ctx, "map", null)));
        node.then(Commands.literal("economy")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> uiScreen(ctx, "economy", StringArgumentType.getString(ctx, "id")))));
        node.then(Commands.literal("army")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> uiScreen(ctx, "army", StringArgumentType.getString(ctx, "id")))));
        node.then(Commands.literal("social")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> uiScreen(ctx, "social", StringArgumentType.getString(ctx, "id")))));
        return node;
    }

    private static int uiScreen(CommandContext<CommandSourceStack> ctx, String kind, String id) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player;
        try {
            player = src.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.translatable("commands.factionswar.ui.player_required"));
            return 0;
        }
        Faction faction = null;
        if (id != null) {
            faction = FactionManager.data(src.getServer()).getFaction(id);
            if (faction == null) {
                src.sendFailure(Component.translatable("commands.factionswar.not_found", id));
                return 0;
            }
        }
        dev.factions.war.ui.FactionUiPayload payload =
                dev.factions.war.ui.FactionUiService.build(src.getServer(), kind, faction);
        if (payload == null) {
            src.sendFailure(Component.translatable("commands.factionswar.ui.unknown", kind));
            return 0;
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
        return 1;
    }

    private static int chronicle(CommandContext<CommandSourceStack> ctx) {
        List<ChronicleEvent> events = FactionManager.data(ctx.getSource().getServer()).chronicle();
        int shown = Math.min(events.size(), 25);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.chronicle.header", events.size()), false);
        for (int i = events.size() - shown; i < events.size(); i++) {
            ChronicleEvent e = events.get(i);
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.chronicle.entry",
                    e.gameTime(), e.type(),
                    String.join(", ", e.participants()), e.place()), false);
        }
        return shown;
    }

    private static int economy(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionSaveData data = FactionManager.data(src.getServer());
        dev.factions.war.faction.FactionWorldData worldData = data.getOrCreateWorldData(id);
        Map<String, Integer> counts = dev.factions.war.economy.StorageManager.countItems(
                src.getServer(), worldData);
        int breadStock = counts.getOrDefault("minecraft:bread", 0);
        int breadPrice = dev.factions.war.economy.PriceModel.price("minecraft:bread",
                breadStock, dev.factions.war.config.FactionsWarConfig.FOOD_PRICE_TARGET_STOCK.get(),
                dev.factions.war.config.FactionsWarConfig.FOOD_PRICE_SCARCITY_STEP.get());
        int exchangeRate = dev.factions.war.economy.ExchangeManager.currentRate(
                src.getServer(), worldData);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.economy.bread",
                breadStock, breadPrice), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.economy.exchange",
                exchangeRate), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.economy.producers",
                worldData.pendingProducerPay()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.economy.tax",
                dev.factions.war.config.FactionsWarConfig.TAX_RATE_PERCENT.get()), false);
        dev.factions.war.economy.TreasuryManager.Report report = TreasuryManager.audit(
                src.getServer(), f);
        if (report != null) {
            src.sendSuccess(() -> Component.translatable("commands.factionswar.economy.treasury",
                    report.totalIronMinor, report.totalGoldMinor, report.diamonds), false);
        }
        src.sendSuccess(() -> Component.translatable("commands.factionswar.economy.businesses",
                worldData.businessCount()), false);
        return 1;
    }

    private static int build(CommandContext<CommandSourceStack> ctx, String id, String type) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionSaveData data = FactionManager.data(src.getServer());
        dev.factions.war.faction.FactionWorldData worldData = data.getOrCreateWorldData(id);
        String result = dev.factions.war.build.ConstructionManager.startProject(
                src.getServer(), f, worldData, type);
        if (dev.factions.war.build.ConstructionManager.STARTED.equals(result)
                && !worldData.sites().isEmpty()) {
            dev.factions.war.build.ConstructionSite site =
                    worldData.sites().get(worldData.sites().size() - 1);
            src.sendSuccess(() -> Component.translatable("commands.factionswar.build.started",
                    f.name(), type, site.origin().toShortString()), false);
            return 1;
        }
        final String key = "commands.factionswar.build." + result;
        src.sendFailure(Component.translatable(key, type));
        return 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> taskNode() {
        return Commands.literal("task")
                .then(Commands.argument("id", StringArgumentType.string())
                        .then(Commands.literal("build")
                                .then(Commands.argument("type", StringArgumentType.string())
                                        .executes(ctx -> taskCommand(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                "build:" + StringArgumentType.getString(ctx, "type")))))
                        .then(Commands.literal("mobilize")
                                .executes(ctx -> taskCommand(ctx,
                                        StringArgumentType.getString(ctx, "id"), "mobilize")))
                        .then(Commands.literal("demobilize")
                                .executes(ctx -> taskCommand(ctx,
                                        StringArgumentType.getString(ctx, "id"), "demobilize")))
                        .then(Commands.literal("peace")
                                .then(Commands.argument("other", StringArgumentType.string())
                                        .executes(ctx -> taskCommand(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                "peace:" + StringArgumentType.getString(ctx, "other")))))
                        .then(Commands.literal("war")
                                .then(Commands.argument("other", StringArgumentType.string())
                                        .executes(ctx -> taskCommand(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                "war:" + StringArgumentType.getString(ctx, "other"))))));
    }

    private static int taskCommand(CommandContext<CommandSourceStack> ctx, String id, String task) {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        String[] parts = task.split(":", 2);
        String head = parts[0];
        String arg = parts.length > 1 ? parts[1] : "";
        boolean valid = switch (head) {
            case "build" -> dev.factions.war.build.Blueprints.byName(arg) != null
                    || dev.factions.war.build.StyledBlueprints.isStyledKind(
                            arg.toLowerCase());
            case "mobilize", "demobilize" -> true;
            case "peace", "war" -> !arg.isBlank() && !arg.equals(id)
                    && requireFaction(ctx, arg) != null;
            default -> false;
        };
        if (!valid) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.task.unknown", task));
            return 0;
        }
        FactionManager.data(ctx.getSource().getServer()).getOrCreateWorldData(id)
                .queueBrainTask(task);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.task.queued", f.name(), task), true);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> brainNode() {
        return Commands.literal("brain")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> brainCommand(ctx,
                                StringArgumentType.getString(ctx, "id"))));
    }

    private static int brainCommand(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.brain.header", f.civNumber(), f.name()), false);
        float[] scores = dev.factions.war.ai.FactionBrainManager.lastScores(id);
        String action = dev.factions.war.ai.FactionBrainManager.lastActionName(id);
        if (scores != null && action != null) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.brain.action", action), false);
            for (int k = 0; k < scores.length && k < dev.factions.war.ai.FactionBrain.ACTION_NAMES.size(); k++) {
                final int idx = k;
                src.sendSuccess(() -> Component.translatable(
                        "commands.factionswar.brain.score",
                        dev.factions.war.ai.FactionBrain.ACTION_NAMES.get(idx),
                        String.format("%.2f", scores[idx])), false);
            }
        } else {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.brain.idle"), false);
        }
        java.util.List<String> tasks = FactionManager.data(src.getServer())
                .getWorldData(id) == null
                ? java.util.List.of()
                : FactionManager.data(src.getServer()).getWorldData(id).brainTasks();
        if (tasks.isEmpty()) {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.brain.tasks_none"), false);
        } else {
            src.sendSuccess(() -> Component.translatable(
                    "commands.factionswar.brain.tasks", String.join(", ", tasks)), false);
        }
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> colonyNode() {
        return Commands.literal("colony")
                .then(Commands.argument("id", StringArgumentType.string())
                        .executes(ctx -> colonyList(ctx, StringArgumentType.getString(ctx, "id")))
                        .then(Commands.literal("found")
                                .then(Commands.argument("type", StringArgumentType.string())
                                        .executes(ctx -> colonyFound(ctx,
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "type"))))));
    }

    private static int colonyList(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        var colonies = FactionManager.data(ctx.getSource().getServer())
                .getOrCreateWorldData(id).colonies();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.colony.header", f.name(), colonies.size()), false);
        for (dev.factions.war.colony.Colony c : colonies) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.colony.entry",
                    c.type().name().toLowerCase(), c.id(),
                    c.pos().getX() + " " + c.pos().getY() + " " + c.pos().getZ()), false);
        }
        return colonies.size();
    }

    private static int colonyFound(CommandContext<CommandSourceStack> ctx, String id, String type) {
        Faction f = requireFaction(ctx, id);
        if (f == null || !requireKing(ctx, f)) {
            return 0;
        }
        dev.factions.war.colony.ColonyType colonyType =
                dev.factions.war.colony.ColonyType.parse(type);
        if (colonyType == null) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.factionswar.colony.unknown_type", type));
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        String error = dev.factions.war.colony.ColonyManager.found(
                src.getServer(), FactionManager.data(src.getServer()),
                f, FactionManager.data(src.getServer()).getOrCreateWorldData(id), colonyType);
        if (error != null) {
            src.sendFailure(Component.translatable(
                    "commands.factionswar.colony." + error, colonyType.name().toLowerCase()));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.colony.founded", f.name(),
                colonyType.name().toLowerCase()), true);
        return 1;
    }

    private static int styles(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        java.util.List<dev.factions.war.build.ArchStyle> styles =
                dev.factions.war.build.ArchStyles.of(id);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.factionswar.styles.header", f.name(), styles.size()), false);
        for (dev.factions.war.build.ArchStyle s : styles) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.factionswar.styles.entry",
                    s.id(), s.wall(), s.accent(), s.roof()), false);
        }
        return styles.size();
    }

    private static int buildings(CommandContext<CommandSourceStack> ctx, String id) {
        Faction f = requireFaction(ctx, id);
        if (f == null) {
            return 0;
        }
        CommandSourceStack src = ctx.getSource();
        FactionSaveData data = FactionManager.data(src.getServer());
        dev.factions.war.faction.FactionWorldData worldData = data.getOrCreateWorldData(id);
        var sites = worldData.sites();
        src.sendSuccess(() -> Component.translatable(
                "commands.factionswar.buildings.header", sites.size()), false);
        for (dev.factions.war.build.ConstructionSite site : sites) {
            dev.factions.war.build.Blueprint blueprint =
                    dev.factions.war.build.Blueprints.byName(site.type());
            int total = blueprint == null ? 0 : blueprint.size();
            Component state = site.done()
                    ? Component.translatable("commands.factionswar.buildings.state_done")
                    : Component.translatable("commands.factionswar.buildings.state_progress",
                            site.nextIndex(), total);
            src.sendSuccess(() -> Component.translatable("commands.factionswar.buildings.entry",
                    site.type(), state, site.origin().toShortString()), false);
        }
        return sites.size();
    }

    private static int debug(CommandContext<CommandSourceStack> ctx) {
        FactionSaveData data = FactionManager.data(ctx.getSource().getServer());
        CommandSourceStack src = ctx.getSource();
        src.sendSuccess(() -> Component.translatable("commands.factionswar.debug.factions",
                data.factions().size()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.debug.profiles",
                data.profiles().size()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.debug.chronicle",
                data.chronicle().size(), data.chronicleLimit()), false);
        src.sendSuccess(() -> Component.translatable("commands.factionswar.debug.presets",
                dev.factions.war.faction.FactionDefinitionRegistry.all().size()), false);
        long attached = data.profiles().keySet().stream()
                .filter(uuid -> data.getProfile(uuid) != null).count();
        src.sendSuccess(() -> Component.translatable("commands.factionswar.debug.profiles_ok", attached), false);
        return 1;
    }
}
