package lean.client.mixin;

import lean.client.feature.Blur;
import lean.client.feature.Freelook;
import lean.client.feature.Tweaks;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hurt Cam, Freelook and Motion Blur. */
@Mixin(EntityRenderer.class)
public abstract class MixinEntityRendererTweaks {
    /** The hurt shake tilts the camera by up to 14 degrees. */
    @ModifyConstant(method = "hurtCameraEffect", constant = @Constant(floatValue = 14.0F), require = 0)
    private float lean$hurtShake(float degrees) {
        return Tweaks.hurtCam ? degrees * Tweaks.hurtShake : degrees;
    }

    /** Mouse look: Freelook turns the camera instead of the player while it is on. */
    @Redirect(method = "updateCameraAndRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/EntityClientPlayerMP;setAngles(FF)V"))
    private void lean$look(EntityClientPlayerMP player, float yaw, float pitch) {
        if (!Freelook.look(yaw, pitch)) {
            player.setAngles(yaw, pitch);
        }
    }

    @Inject(method = "orientCamera", at = @At("HEAD"), require = 0)
    private void lean$cameraStart(float partialTicks, CallbackInfo ci) {
        if (Freelook.active) {
            Freelook.beforeCamera();
        }
    }

    @Inject(method = "orientCamera", at = @At("RETURN"), require = 0)
    private void lean$cameraEnd(float partialTicks, CallbackInfo ci) {
        if (Freelook.active) {
            Freelook.afterCamera();
        }
    }

    @Inject(method = "updateCameraAndRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;renderWorld(FJ)V", shift = At.Shift.AFTER))
    private void lean$afterWorld(float partialTicks, CallbackInfo ci) {
        if (Tweaks.motionBlur) {
            Blur.motion();
        }
    }
}
