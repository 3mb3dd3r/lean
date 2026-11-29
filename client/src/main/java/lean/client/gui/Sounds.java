package lean.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;

/** The game's own button click, for Lean's menus. */
final class Sounds {
    private static final ResourceLocation CLICK = new ResourceLocation("gui.button.press");

    private Sounds() {
    }

    static void click(Minecraft mc) {
        mc.getSoundHandler().playSound(PositionedSoundRecord.createPositionedSoundRecord(CLICK, 1.0F));
    }
}
