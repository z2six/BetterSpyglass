package net.z2six.betterspyglass.stream;

import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ViewportEvent;

public final class SpyglassFogController {
    private static final float FOG_START_DISTANCE = 1_000_000.0F;
    private static final float FOG_END_DISTANCE = 2_000_000.0F;
    private static boolean fogDisabled;

    private SpyglassFogController() {}

    public static void setFogDisabled(boolean disabled) {
        fogDisabled = disabled;
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }

        if (fogDisabled) {
            event.setNearPlaneDistance(FOG_START_DISTANCE);
            event.setFarPlaneDistance(FOG_END_DISTANCE);
            event.setFogShape(FogShape.CYLINDER);
            event.setCanceled(true);
            return;
        }

        boolean scopedSpyglass = minecraft.player.isScoping() && minecraft.player.getUseItem().is(Items.SPYGLASS);
        if (!scopedSpyglass) {
            return;
        }

        if (event.getType() != FogType.NONE) {
            return;
        }

        event.setNearPlaneDistance(FOG_START_DISTANCE);
        event.setFarPlaneDistance(FOG_END_DISTANCE);
        event.setFogShape(FogShape.CYLINDER);
        event.setCanceled(true);
    }
}
