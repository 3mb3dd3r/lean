package lean.client.mixin;

import lean.client.feature.Tweaks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Hit Color (the red hurt tint), Glint Colorizer on armor, and Nametags (own name, background). */
@Mixin(RendererLivingEntity.class)
public abstract class MixinRendererLivingEntity {
    @Redirect(method = "doRender(Lnet/minecraft/entity/EntityLivingBase;DDDFF)V", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private void lean$color(float r, float g, float b, float a) {
        if (Tweaks.isHurtTint(r, g, b, a)) {
            GL11.glColor4f(r * Tweaks.hitR, r * Tweaks.hitG, r * Tweaks.hitB, Tweaks.hitA);
        } else if (Tweaks.glint && Tweaks.isGlint(r, g, b)) {
            Tweaks.glintPotionColor = -1; // armor is never a potion
            Tweaks.glintColor(r, g, b, a);
        } else {
            GL11.glColor4f(r, g, b, a);
        }
    }

    /** The game hides the name of the player you are; Nametags can show it in third person. */
    @Redirect(method = "canRenderName", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/RenderManager;livingPlayer:Lnet/minecraft/entity/EntityLivingBase;"))
    private EntityLivingBase lean$viewer(RenderManager manager) {
        return Tweaks.nametags && Tweaks.nametagOwn ? null : manager.livingPlayer;
    }

    @Redirect(method = "passSpecialRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;setColorRGBA_F(FFFF)V"))
    private void lean$sneakLabel(Tessellator t, float r, float g, float b, float a) {
        t.setColorRGBA_F(r, g, b, Tweaks.nametags ? Tweaks.nametagBackground : a);
    }
}
