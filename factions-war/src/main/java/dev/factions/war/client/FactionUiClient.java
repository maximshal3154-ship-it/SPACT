package dev.factions.war.client;

import dev.factions.war.ui.FactionUiPayload;
import net.minecraft.client.Minecraft;

/**
 * Client entry point for faction screens (stage 18). Referenced only from a
 * lazy lambda in FactionUiNet, never loaded on the dedicated server.
 */
public final class FactionUiClient {

    public static final String KIND_MAP = "map";

    private FactionUiClient() {
    }

    public static void open(FactionUiPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            if (KIND_MAP.equals(payload.kind())) {
                minecraft.setScreen(new FactionMapScreen(payload));
            } else {
                minecraft.setScreen(new FactionTextScreen(payload));
            }
        });
    }
}
