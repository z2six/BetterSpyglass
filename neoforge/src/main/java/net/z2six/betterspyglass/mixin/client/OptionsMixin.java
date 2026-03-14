package net.z2six.betterspyglass.mixin.client;

import net.minecraft.client.Options;
import net.z2six.betterspyglass.stream.SpyglassClientRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
public abstract class OptionsMixin {
    @Inject(method = "getEffectiveRenderDistance", at = @At("RETURN"), cancellable = true)
    private void betterSpyglass$extendScopedRenderDistance(CallbackInfoReturnable<Integer> callbackInfo) {
        int scopedOverride = SpyglassClientRenderState.getScopedRenderDistanceOverride();
        if (scopedOverride > callbackInfo.getReturnValueI()) {
            callbackInfo.setReturnValue(scopedOverride);
        }
    }
}
