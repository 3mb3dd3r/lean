package lean.client.mixin;

import lean.client.feature.Skins;
import net.minecraft.client.renderer.tileentity.TileEntitySkullRenderer;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Player heads use a 64x32 head model; with a 64x64 skin bound, halve the texture's height so the
 * head still reads the top of the skin.
 */
@Mixin(TileEntitySkullRenderer.class)
public abstract class MixinTileEntitySkullRenderer extends TileEntitySpecialRenderer {
    private boolean lean$halved;

    @Redirect(method = "func_152674_a", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/tileentity/TileEntitySkullRenderer;bindTexture(Lnet/minecraft/util/ResourceLocation;)V"))
    private void lean$bindTexture(TileEntitySkullRenderer self, ResourceLocation texture) {
        bindTexture(texture);
        if (!lean$halved && Skins.ENABLED && Skins.isModern(texture)) {
            lean$halved = true;
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            GL11.glPushMatrix();
            GL11.glScalef(1f, 0.5f, 1f);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        }
    }

    @Inject(method = "func_152674_a", at = @At("RETURN"))
    private void lean$restoreTexture(CallbackInfo ci) {
        if (lean$halved) {
            lean$halved = false;
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        }
    }
}
