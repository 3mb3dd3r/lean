package lean.client.mixin;

import lean.client.feature.Badges;
import lean.client.feature.Tweaks;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Nametags: background opacity and text shadow. Lean Badge: the icon left of the name. */
@Mixin(Render.class)
public abstract class MixinRender {
    @Redirect(method = "renderLivingLabel", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;setColorRGBA_F(FFFF)V"))
    private void lean$labelBackground(Tessellator t, float r, float g, float b, float a) {
        t.setColorRGBA_F(r, g, b, Tweaks.nametags ? Tweaks.nametagBackground : a);
    }

    @Redirect(method = "renderLivingLabel", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()I"))
    private int lean$labelDraw(Tessellator t) {
        if (Badges.label) {
            Badges.labelBackground(t);
        }
        return t.draw();
    }

    @Redirect(method = "renderLivingLabel", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I"))
    private int lean$labelText(FontRenderer font, String text, int x, int y, int color) {
        int r;
        if (Tweaks.nametags && Tweaks.nametagShadow && color == -1) {
            r = font.drawStringWithShadow(text, x, y, color);
        } else {
            r = font.drawString(text, x, y, color);
        }
        if (Badges.label) {
            Badges.labelIcon(color);
        }
        return r;
    }
}
