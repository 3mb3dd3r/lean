package lean.client.mixin;

import lean.client.feature.Skins;
import net.minecraft.client.renderer.ImageBufferDownload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.awt.image.BufferedImage;

/** Keeps 64x64 skins whole instead of cutting them to the 1.7 layout (see {@link Skins}). */
@Mixin(ImageBufferDownload.class)
public abstract class MixinImageBufferDownload {
    @Inject(method = "parseUserSkin", at = @At("HEAD"), cancellable = true)
    private void lean$parseUserSkin(BufferedImage in, CallbackInfoReturnable<BufferedImage> cir) {
        if (Skins.ENABLED && in != null && in.getWidth() == 64 && in.getHeight() == 64) {
            cir.setReturnValue(Skins.modern(in));
        }
    }
}
