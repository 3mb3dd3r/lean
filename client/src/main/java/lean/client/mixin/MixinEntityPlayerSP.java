package lean.client.mixin;

import lean.client.feature.Tweaks;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particle Changer: more crit and sharpness particles per hit. */
@Mixin(EntityPlayerSP.class)
public abstract class MixinEntityPlayerSP {
    private boolean lean$repeating;

    @Shadow public abstract void onCriticalHit(Entity target);
    @Shadow public abstract void onEnchantmentCritical(Entity target);

    @Inject(method = "onCriticalHit", at = @At("RETURN"), require = 0)
    private void lean$crit(Entity target, CallbackInfo ci) {
        if (Tweaks.particles && Tweaks.critMultiplier > 1 && !lean$repeating) {
            lean$repeating = true;
            for (int i = 1; i < Tweaks.critMultiplier; i++) {
                onCriticalHit(target);
            }
            lean$repeating = false;
        }
    }

    @Inject(method = "onEnchantmentCritical", at = @At("RETURN"), require = 0)
    private void lean$sharp(Entity target, CallbackInfo ci) {
        if (Tweaks.particles && Tweaks.critMultiplier > 1 && !lean$repeating) {
            lean$repeating = true;
            for (int i = 1; i < Tweaks.critMultiplier; i++) {
                onEnchantmentCritical(target);
            }
            lean$repeating = false;
        }
    }
}
