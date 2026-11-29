package lean.client.mixin;

import lean.client.feature.Tweaks;
import lean.client.feature.WorldDraw;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.AxisAlignedBB;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Block Outline: color, line width and an optional fill. */
@Mixin(RenderGlobal.class)
public abstract class MixinRenderGlobal {
    @Redirect(method = "drawSelectionBox", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private void lean$outlineColor(float r, float g, float b, float a) {
        if (Tweaks.outline) {
            WorldDraw.color(Tweaks.outlineColor);
        } else {
            GL11.glColor4f(r, g, b, a);
        }
    }

    @Redirect(method = "drawSelectionBox", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glLineWidth(F)V", remap = false))
    private void lean$outlineWidth(float width) {
        GL11.glLineWidth(Tweaks.outline ? Tweaks.outlineWidth : width);
    }

    @Redirect(method = "drawSelectionBox", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;drawOutlinedBoundingBox(Lnet/minecraft/util/AxisAlignedBB;I)V"))
    private void lean$outlineBox(AxisAlignedBB box, int color) {
        if (Tweaks.outline && Tweaks.outlineFill) {
            WorldDraw.color(Tweaks.outlineFillColor);
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            WorldDraw.box(t, box);
            t.draw();
            WorldDraw.color(Tweaks.outlineColor);
        }
        RenderGlobal.drawOutlinedBoundingBox(box, color);
    }
}
