package lean.client.mixin;

import lean.client.feature.ItemPhysics;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Held items: Glint Colorizer and Shiny Pots. */
@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer {
    @Redirect(method = "renderItem", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;hasEffect()Z"))
    private boolean lean$heldGlint(ItemStack stack) {
        return ItemPhysics.hasEffect(stack);
    }

    @Redirect(method = "renderItem", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private void lean$heldColor(float r, float g, float b, float a) {
        ItemPhysics.color(r, g, b, a);
    }
}
