package net.z2six.betterspyglass.stream;

import java.util.List;

public final class SpyglassDebugHudState {
    private static SpyglassDebugPayload latestPayload = new SpyglassDebugPayload(
        false,
        false,
        0,
        0,
        0,
        0,
        0,
        0,
        Integer.MIN_VALUE,
        Integer.MIN_VALUE,
        Integer.MIN_VALUE,
        Double.NaN,
        Double.NaN,
        Double.NaN,
        List.of("Zooming: no")
    );
    private static long updatedAtMillis;

    private SpyglassDebugHudState() {}

    public static void accept(SpyglassDebugPayload payload) {
        latestPayload = payload;
        updatedAtMillis = System.currentTimeMillis();
        SpyglassDebugFileLog.logRuntimeThrottled(
            "debug-payload-raw",
            "BetterSpyglass Runtime | payload received -> active=" + payload.active()
                + " | remoteViewport=" + payload.remoteViewportActive()
                + " | normalView=" + payload.normalViewDistance()
                + " | chunkCacheRadius=" + payload.chunkCacheRadius()
                + " | focus=" + payload.focusChunkX() + "," + payload.focusChunkZ()
                + " | scopedViewRadius=" + payload.scopedViewRadius(),
            250L
        );
        SpyglassClientRenderState.applyPayload(payload);
        SpyglassDebugFileLog.accept(payload);
    }

    public static SpyglassDebugPayload latest() {
        return latestPayload;
    }

    public static boolean isFresh(long maxAgeMillis) {
        return System.currentTimeMillis() - updatedAtMillis <= maxAgeMillis;
    }
}
