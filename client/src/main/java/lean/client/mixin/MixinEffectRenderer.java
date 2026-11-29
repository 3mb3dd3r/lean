package lean.client.mixin;

import lean.client.feature.Tweaks;
import net.minecraft.client.particle.EffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** Particle Changer: keeps only a share of new particles (fewer particles, more FPS). */
@Mixin(EffectRenderer.class)
public abstract class MixinEffectRenderer {
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(method = "addEffect", require = 0,
        at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z", remap = false))
    private boolean lean$add(List list, Object fx) {
        if (Tweaks.particles && !Tweaks.keepParticle(fx)) {
            return false;
        }
        return list.add(fx);
    }
}
