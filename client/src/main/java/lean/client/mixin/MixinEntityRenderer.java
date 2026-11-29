package lean.client.mixin;

import lean.client.LeanClient;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer {
    /** Draws waypoints after the world and before the hand, while the world camera is still set up. */
    @Inject(method = "renderWorld",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;renderHand(FI)V"))
    private void lean$beforeHand(float partialTicks, long finishTimeNano, CallbackInfo ci) {
        LeanClient.get().onRenderWorld(partialTicks);
    }

    /**
     * Zoom: narrows the world's field of view (not the hand's). Optional (require 0): if a
     * changed game class has no such method, zoom is simply off instead of the game failing.
     */
    @Inject(method = "getFOVModifier", at = @At("RETURN"), cancellable = true, require = 0)
    private void lean$fov(float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        if (useFovSetting) {
            cir.setReturnValue(LeanClient.get().zoomFov(cir.getReturnValue()));
        }
    }
}
