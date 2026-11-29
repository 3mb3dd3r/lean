package lean.client.mixin;

import lean.client.feature.Tweaks;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Nametags: background opacity and text shadow. */
@Mixin(Render.class)
public abstract class MixinRender {
    @Redirect(method = "renderLivingLabel", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;setColorRGBA_F(FFFF)V"))
    private void lean$labelBackground(Tessellator t, float r, float g, float b, float a) {
        t.setColorRGBA_F(r, g, b, Tweaks.nametags ? Tweaks.nametagBackground : a);
    }

    @Redirect(method = "renderLivingLabel", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I"))
    private int lean$labelText(FontRenderer font, String text, int x, int y, int color) {
        if (Tweaks.nametags && Tweaks.nametagShadow && color == -1) {
            return font.drawStringWithShadow(text, x, y, color);
        }
        return font.drawString(text, x, y, color);
    }
}
