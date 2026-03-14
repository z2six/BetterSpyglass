package net.z2six.betterspyglass.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.z2six.betterspyglass.stream.SpyglassClientRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setRotation(float yaw, float pitch, float roll);

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Inject(method = "setup", at = @At("TAIL"))
    private void betterSpyglass$applyRemoteViewport(BlockGetter level, Entity entity, boolean detached, boolean mirror, float partialTick, CallbackInfo callbackInfo) {
        if (!SpyglassClientRenderState.shouldUseRemoteCamera()) {
            return;
        }

        Vec3 remoteCameraPosition = SpyglassClientRenderState.getRemoteCameraPosition();
        if (remoteCameraPosition == null) {
            return;
        }

        this.setRotation(entity.getViewYRot(partialTick), entity.getViewXRot(partialTick), 0.0F);
        this.setPosition(remoteCameraPosition);
    }
}
