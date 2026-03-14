package net.z2six.betterspyglass.stream;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

public final class SpyglassDebugHud {
    private static final int HUD_LEFT = 8;
    private static final int HUD_TOP = 8;
    private static final int LINE_HEIGHT = 10;
    private static final long STALE_AFTER_MILLIS = 2_000L;

    private SpyglassDebugHud() {}

    public static void onRenderGuiLayer(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.CROSSHAIR.equals(event.getName())) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }

        SpyglassDebugPayload payload = SpyglassDebugHudState.latest();
        if (!minecraft.player.isScoping() && (!payload.active() || !SpyglassDebugHudState.isFresh(STALE_AFTER_MILLIS))) {
            return;
        }

        SpyglassDebugFileLog.accept(payload);
        render(event.getGuiGraphics(), minecraft.font, payload.lines());
    }

    private static void render(GuiGraphics guiGraphics, Font font, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }

        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, font.width(line));
        }

        int height = lines.size() * LINE_HEIGHT + 6;
        guiGraphics.fill(HUD_LEFT - 3, HUD_TOP - 3, HUD_LEFT + maxWidth + 5, HUD_TOP + height, 0xA0000000);

        int y = HUD_TOP;
        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? 0x7CFFB2 : 0xFFFFFF;
            guiGraphics.drawString(font, lines.get(i), HUD_LEFT, y, color, false);
            y += LINE_HEIGHT;
        }
    }
}
