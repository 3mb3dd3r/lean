package lean.client.mixin;

import lean.client.LeanClient;
import lean.client.feature.Crosshair;
import lean.client.feature.Tweaks;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.scoreboard.ScoreObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiIngame.class)
public abstract class MixinGuiIngame {
    @Shadow private void renderScoreboard(ScoreObjective objective, int height, int width, FontRenderer font) {}

    @Inject(method = "renderGameOverlay", at = @At("RETURN"))
    private void lean$renderGameOverlay(float partialTicks, boolean hasScreen, int mouseX, int mouseY, CallbackInfo ci) {
        LeanClient.get().onRenderHud();
    }

    /** The crosshair is the 16x16 icon at (0, 0); Crosshair draws its own in its place. */
    @Redirect(method = "renderGameOverlay", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;drawTexturedModalRect(IIIIII)V"))
    private void lean$icon(GuiIngame gui, int x, int y, int u, int v, int w, int h) {
        if (u == 0 && v == 0 && w == 16 && h == 16 && Crosshair.on()) {
            Crosshair.draw(x + 7, y + 7);
        } else {
            gui.drawTexturedModalRect(x, y, u, v, w, h);
        }
    }

    /** Scoreboard draws the sidebar itself, as a HUD element you can move. */
    @Redirect(method = "renderGameOverlay", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;renderScoreboard(Lnet/minecraft/scoreboard/ScoreObjective;IILnet/minecraft/client/gui/FontRenderer;)V"))
    private void lean$sidebar(GuiIngame gui, ScoreObjective objective, int height, int width, FontRenderer font) {
        if (!Tweaks.scoreboard) {
            renderScoreboard(objective, height, width, font);
        }
    }
}
