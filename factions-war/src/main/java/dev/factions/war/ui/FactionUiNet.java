package dev.factions.war.ui;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Networking registration (stage 18). Registered on both dists: the dedicated
 * server needs the payload type to be able to send it. The handler body is the
 * only place the client class is referenced, so it is lazily class-loaded and
 * never touched on the server.
 */
public final class FactionUiNet {

    private FactionUiNet() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(FactionUiPayload.TYPE, FactionUiPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        dev.factions.war.client.FactionUiClient.open(payload)));
    }
}
