package lean.client.mixin;

import lean.client.LeanClient;
import lean.client.hud.HudEditorScreen;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A "HUD Adjuster" button in the Escape menu, in the empty row between Statistics and Options. */
@Mixin(GuiIngameMenu.class)
public abstract class MixinGuiIngameMenu extends GuiScreen {
    private static final int LEAN_HUD_BUTTON = 0x4C45;

    @SuppressWarnings("unchecked")
    @Inject(method = "initGui", at = @At("RETURN"))
    private void lean$initGui(CallbackInfo ci) {
        buttonList.add(new GuiButton(LEAN_HUD_BUTTON, width / 2 - 100, height / 4 + 72 - 16, "HUD Adjuster"));
    }

    @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true)
    private void lean$actionPerformed(GuiButton button, CallbackInfo ci) {
        if (button.id == LEAN_HUD_BUTTON) {
            ci.cancel();
            mc.displayGuiScreen(new HudEditorScreen(LeanClient.get()));
        }
    }
}
