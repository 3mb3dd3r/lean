package lean.client.mixin;

import lean.client.feature.Skins;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws each player with the model that fits their skin: vanilla, 1.8 classic or 1.8 slim. */
@Mixin(RenderPlayer.class)
public abstract class MixinRenderPlayer extends RendererLivingEntity {
    @Shadow private ModelBiped modelBipedMain;
    private ModelBiped lean$vanillaModel;

    private MixinRenderPlayer() {
        super(null, 0f);
    }

    private void lean$pickModel(AbstractClientPlayer player) {
        if (lean$vanillaModel == null) {
            lean$vanillaModel = modelBipedMain;
        }
        ModelBiped model = Skins.model(player.getLocationSkin(), lean$vanillaModel);
        modelBipedMain = model;
        mainModel = model;
    }

    @Inject(method = "doRender(Lnet/minecraft/client/entity/AbstractClientPlayer;DDDFF)V", at = @At("HEAD"))
    private void lean$doRender(AbstractClientPlayer player, double x, double y, double z, float yaw, float partialTicks, CallbackInfo ci) {
        lean$pickModel(player);
    }

    @Inject(method = "renderFirstPersonArm", at = @At("HEAD"))
    private void lean$firstPersonArm(EntityPlayer player, CallbackInfo ci) {
        if (player instanceof AbstractClientPlayer) {
            lean$pickModel((AbstractClientPlayer) player);
        }
    }
}
