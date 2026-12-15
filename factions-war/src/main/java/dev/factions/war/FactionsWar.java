package dev.factions.war;

import com.mojang.logging.LogUtils;
import dev.factions.war.command.FactionCommands;
import dev.factions.war.config.FactionsWarConfig;
import dev.factions.war.faction.FactionDefinitionRegistry;
import dev.factions.war.member.MembershipAttachments;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/**
 * Factions War — autonomous civilization simulation core (stages 1-2, partial 6).
 * Vanilla content only: the mod adds logic, data and interfaces, never new
 * blocks, items or entity types (spec 2).
 */
@Mod(FactionsWar.MOD_ID)
public final class FactionsWar {

    public static final String MOD_ID = "factionswar";
    public static final Logger LOGGER = LogUtils.getLogger();

    public FactionsWar(IEventBus modEventBus, ModContainer modContainer) {
        MembershipAttachments.register(modEventBus);
        modEventBus.addListener(dev.factions.war.ui.FactionUiNet::register);
        modContainer.registerConfig(ModConfig.Type.COMMON, FactionsWarConfig.SPEC, "factionswar-common.toml");

        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(dev.factions.war.sim.BrainManager.class);
        NeoForge.EVENT_BUS.register(dev.factions.war.social.SocialManager.class);

        LOGGER.info("Factions War core initialized (vanilla-content-only build)");
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        FactionDefinitionRegistry.loadFromServer(server);
        dev.factions.war.faction.FactionSaveData.get(server)
                .setChronicleLimit(FactionsWarConfig.CHRONICLE_LIMIT.get());
        LOGGER.info("Factions War: world data ready, {} faction presets loaded",
                FactionDefinitionRegistry.all().size());
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        FactionCommands.register(event.getDispatcher());
    }
}
