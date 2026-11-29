package lean.client.mixin;

import lean.client.feature.Tweaks;
import lean.client.feature.WorldDraw;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Hitboxes (Sketchy): the game's F3+B boxes, styled, optionally for players only. */
@Mixin(RenderManager.class)
public abstract class MixinRenderManager {
    @Shadow private void renderDebugBoundingBox(Entity entity, double x, double y, double z, float yaw, float partialTicks) {}

    @Redirect(method = "doRenderEntity", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/RenderManager;debugBoundingBox:Z"))
    private boolean lean$boxesOn() {
        return RenderManager.debugBoundingBox || Tweaks.hitboxes;
    }

    @Redirect(method = "doRenderEntity", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderDebugBoundingBox(Lnet/minecraft/entity/Entity;DDDFF)V"))
    private void lean$box(RenderManager self, Entity entity, double x, double y, double z, float yaw, float partialTicks) {
        if (!Tweaks.hitboxes) {
            renderDebugBoundingBox(entity, x, y, z, yaw, partialTicks);
        } else if (!Tweaks.hitboxPlayersOnly || entity instanceof EntityPlayer) {
            WorldDraw.hitbox(entity, x, y, z);
        }
    }
}
