package lean.client.mixin;

import lean.client.feature.Badges;
import lean.client.feature.LunarBadges;
import lean.client.feature.Tweaks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.IChatComponent;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Hit Color (the red hurt tint), Glint Colorizer on armor, Nametags (own name, background), and
 * Lean Badge on name tags (the drawing itself is in MixinRender for standing players).
 */
@Mixin(RendererLivingEntity.class)
public abstract class MixinRendererLivingEntity extends Render {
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

    // ---- Lean Badge ---------------------------------------------------------------------------

    /** A standing player's name: the badge goes on this label only (not the score line under it). */
    @Redirect(method = "renderOffsetLivingLabel", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RendererLivingEntity;renderLivingLabel(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V"))
    private void lean$nameLabel(RendererLivingEntity self, Entity entity, String text, double x, double y, double z, int distance) {
        Badges.beginLabel(entity, text, getFontRendererFromRenderManager());
        renderLivingLabel(entity, text, x, y, z, distance);
        Badges.label = false;
    }

    /** Remembers whose name tag passSpecialRender is on (it asks whether they sneak first). */
    @Redirect(method = "passSpecialRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/EntityLivingBase;isSneaking()Z"))
    private boolean lean$sneaking(EntityLivingBase entity) {
        Badges.labelEntity = entity;
        return entity.isSneaking();
    }

    /** A sneaking player's name is drawn here rather than in renderLivingLabel. */
    @Redirect(method = "passSpecialRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/IChatComponent;getFormattedText()Ljava/lang/String;"))
    private String lean$sneakName(IChatComponent name) {
        String text = name.getFormattedText();
        Entity entity = Badges.labelEntity;
        if ((Badges.on || LunarBadges.on) && entity != null && entity.isSneaking()) {
            Badges.beginLabel(entity, text, getFontRendererFromRenderManager());
        }
        return text;
    }

    @Redirect(method = "passSpecialRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()I"))
    private int lean$sneakBackground(Tessellator t) {
        if (Badges.label) {
            Badges.labelBackground(t);
        }
        return t.draw();
    }

    @Redirect(method = "passSpecialRender", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I"))
    private int lean$sneakText(FontRenderer font, String text, int x, int y, int color) {
        int r = font.drawString(text, x, y, color);
        if (Badges.label) {
            Badges.labelIcon(color);
            Badges.label = false;
        }
        return r;
    }
}
