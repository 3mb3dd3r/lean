package lean.client.feature;

import lean.client.LeanClient;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.util.List;

/**
 * One pass over the inventory per tick, shared by the pot counter and the item counter, and
 * only while one of them is on.
 */
public final class InventoryCounts {
    private final LeanClient client;
    int healthPots;
    int gapples;
    int pearls;
    int debuffs;

    public InventoryCounts(LeanClient client) {
        this.client = client;
    }

    public void tick() {
        healthPots = gapples = pearls = debuffs = 0;
        EntityClientPlayerMP player = client.mc().thePlayer;
        if (player == null || !(client.profile().enabled("potCounter") || client.profile().enabled("itemCounter"))) {
            return;
        }
        for (ItemStack stack : player.inventory.mainInventory) {
            if (stack == null) {
                continue;
            }
            if (stack.getItem() == Items.potionitem) {
                if (ItemPotion.isSplash(stack.getMetadata())) {
                    int kind = splashKind(stack);
                    if (kind == 1) {
                        healthPots += stack.stackSize;
                    } else if (kind == 2) {
                        debuffs += stack.stackSize;
                    }
                }
            } else if (stack.getItem() == Items.golden_apple) {
                gapples += stack.stackSize;
            } else if (stack.getItem() == Items.ender_pearl) {
                pearls += stack.stackSize;
            }
        }
    }

    /** 1 for Instant Health, 2 for a debuff (Slowness or Poison), 0 otherwise. */
    private static int splashKind(ItemStack stack) {
        List<?> effects = Items.potionitem.getEffects(stack);
        if (effects == null) {
            return 0;
        }
        for (Object o : effects) {
            int id = ((PotionEffect) o).getPotionID();
            if (id == Potion.heal.id) {
                return 1;
            }
            if (id == Potion.moveSlowdown.id || id == Potion.poison.id) {
                return 2;
            }
        }
        return 0;
    }
}
