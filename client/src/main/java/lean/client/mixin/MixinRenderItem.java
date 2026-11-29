package lean.client.mixin;

import lean.client.feature.ItemPhysics;
import lean.client.feature.Tweaks;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Dropped items and item icons: Item Physics, 2D Items, Glint Colorizer and Shiny Pots. */
@Mixin(RenderItem.class)
public abstract class MixinRenderItem {
    private static final String DO_RENDER = "doRender(Lnet/minecraft/entity/item/EntityItem;DDDFF)V";

    /** The first thing the item renderer reads of a dropped item is its age: note which item it is. */
    @Redirect(method = DO_RENDER, require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/entity/item/EntityItem;age:I"))
    private int lean$age(EntityItem item) {
        ItemPhysics.current = item;
        return item.age;
    }

    /** The bobbing; Item Physics keeps items on the ground still. */
    @Redirect(method = DO_RENDER, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/MathHelper;sin(F)F"))
    private float lean$bob(float v) {
        return ItemPhysics.grounded() ? -1f : MathHelper.sin(v);
    }

    @Redirect(method = DO_RENDER, require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glRotatef(FFFF)V", remap = false))
    private void lean$spinBlock(float angle, float x, float y, float z) {
        ItemPhysics.rotate(angle, x, y, z, false);
    }

    @Redirect(method = "renderDroppedItem", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glRotatef(FFFF)V", remap = false))
    private void lean$spinFlat(float angle, float x, float y, float z) {
        ItemPhysics.rotate(angle, x, y, z, true);
    }

    /** 2D Items: dropped items as flat sprites, the way fast graphics draws them. */
    @Redirect(method = "renderDroppedItem", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;fancyGraphics:Z"))
    private boolean lean$fancy(GameSettings settings) {
        return settings.fancyGraphics && !Tweaks.items2d;
    }

    @Redirect(method = "renderDroppedItem", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;hasEffect()Z"))
    private boolean lean$droppedGlint(ItemStack stack) {
        return ItemPhysics.hasEffect(stack);
    }

    @Redirect(method = "renderItemAndEffectIntoGUI", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;hasEffect()Z"))
    private boolean lean$iconGlint(ItemStack stack) {
        return ItemPhysics.hasEffect(stack);
    }

    @Redirect(method = "renderDroppedItem", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private void lean$droppedColor(float r, float g, float b, float a) {
        ItemPhysics.color(r, g, b, a);
    }

    @Redirect(method = "renderItemAndEffectIntoGUI", require = 0,
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private void lean$iconColor(float r, float g, float b, float a) {
        ItemPhysics.color(r, g, b, a);
    }
}
