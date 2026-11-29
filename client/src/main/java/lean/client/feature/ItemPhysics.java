package lean.client.feature;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/** Item Physics (dropped items lie still on the ground) and the item side of Glint and Shiny Pots. */
public final class ItemPhysics {
    private ItemPhysics() {}

    /** The dropped item being drawn right now. */
    public static EntityItem current;

    public static boolean grounded() {
        return Tweaks.itemPhysics && current != null && current.onGround;
    }

    /**
     * The spin of a dropped item: on the ground, Item Physics gives it a fixed direction and, for
     * flat items, lays it down. Fixed turns (90 and 180 degrees) are the game's own setup and pass.
     */
    public static void rotate(float angle, float x, float y, float z, boolean flat) {
        if (!grounded() || x != 0f || y != 1f || z != 0f || angle == 180f || angle == 90f || angle == -90f) {
            GL11.glRotatef(angle, x, y, z);
            return;
        }
        GL11.glRotatef(current.hoverStart * 57.29578f, 0f, 1f, 0f);
        if (flat) {
            GL11.glTranslatef(0f, -0.11f, 0f);
            GL11.glRotatef(90f, 1f, 0f, 0f);
        }
    }

    /** Notes a potion's color for Shiny Pots as its glint is about to be drawn. */
    public static boolean hasEffect(ItemStack stack) {
        boolean glint = stack.hasEffect();
        Tweaks.glintPotionColor = glint && Tweaks.shinyPots && stack.getItem() == Items.potionitem
            ? Items.potionitem.getColorFromDamage(stack.getMetadata()) : -1;
        return glint;
    }

    public static void color(float r, float g, float b, float a) {
        if ((Tweaks.glint || Tweaks.shinyPots) && Tweaks.isGlint(r, g, b)) {
            Tweaks.glintColor(r, g, b, a);
        } else {
            GL11.glColor4f(r, g, b, a);
        }
    }
}
