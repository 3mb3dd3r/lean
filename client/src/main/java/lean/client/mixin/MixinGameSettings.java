package lean.client.mixin;

import lean.client.LeanClient;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fullbright raises the gamma setting; options.txt still gets the player's own brightness. */
@Mixin(GameSettings.class)
public abstract class MixinGameSettings {
    @Shadow
    public float gammaSetting;

    private float lean$gamma;

    @Inject(method = "saveOptions", at = @At("HEAD"), require = 0)
    private void lean$beforeSave(CallbackInfo ci) {
        lean$gamma = gammaSetting;
        gammaSetting = LeanClient.get().savedGamma(gammaSetting);
    }

    @Inject(method = "saveOptions", at = @At("RETURN"), require = 0)
    private void lean$afterSave(CallbackInfo ci) {
        gammaSetting = lean$gamma;
    }
}
