package net.z2six.betterspyglass.stream;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class BetterSpyglassNetwork {
    private static final String PROTOCOL_VERSION = "1";

    private BetterSpyglassNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL_VERSION)
            .playToClient(SpyglassDebugPayload.TYPE, SpyglassDebugPayload.STREAM_CODEC, BetterSpyglassNetwork::handleDebugPayload)
            .playToClient(FogOverridePayload.TYPE, FogOverridePayload.STREAM_CODEC, BetterSpyglassNetwork::handleFogOverridePayload);
    }

    private static void handleDebugPayload(SpyglassDebugPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> SpyglassDebugHudState.accept(payload));
    }

    private static void handleFogOverridePayload(FogOverridePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> SpyglassFogController.setFogDisabled(payload.fogDisabled()));
    }
}
