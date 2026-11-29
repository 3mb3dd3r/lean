package lean.client.mixin;

import lean.client.LeanClient;
import lean.client.feature.Borderless;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.player.InventoryPlayer;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MixinMinecraft {
    @Shadow private boolean fullscreen;
    @Shadow public int displayWidth;
    @Shadow public int displayHeight;
    @Shadow public GuiScreen currentScreen;
    @Shadow public GameSettings gameSettings;
    @Shadow public boolean inGameHasFocus;

    @Shadow private void resize(int width, int height) {}
    @Shadow private void updateFramebufferSize() {}
    @Shadow public abstract void resetSize();

    @Inject(method = "startGame", at = @At("RETURN"))
    private void lean$startGame(CallbackInfo ci) {
        LeanClient.get().init((Minecraft) (Object) this);
    }

    @Inject(method = "runTick", at = @At("HEAD"))
    private void lean$runTick(CallbackInfo ci) {
        LeanClient.get().onTick();
    }

    /** Scrolling while zoomed changes the zoom instead of the hotbar slot. Optional (require 0). */
    @Redirect(method = "runTick", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/InventoryPlayer;changeCurrentItem(I)V"))
    private void lean$scroll(InventoryPlayer inventory, int wheel) {
        if (!LeanClient.get().onScroll(wheel)) {
            inventory.changeCurrentItem(wheel);
        }
    }

    /** F11 (and the Fullscreen video setting) use borderless fullscreen instead of a display mode switch. */
    @Inject(method = "toggleFullscreen", at = @At("HEAD"), cancellable = true)
    private void lean$toggleFullscreen(CallbackInfo ci) {
        if (Borderless.EXCLUSIVE) {
            return; // -Dlean.exclusiveFullscreen=true keeps vanilla's display mode switch
        }
        ci.cancel();
        try {
            boolean on = !fullscreen;
            int[] size = on ? Borderless.enter() : Borderless.leave();
            fullscreen = on;
            int w = Math.max(1, size[0]);
            int h = Math.max(1, size[1]);
            if (currentScreen != null) {
                resize(w, h);
            } else {
                displayWidth = w;
                displayHeight = h;
                updateFramebufferSize();
            }
            Display.setVSyncEnabled(gameSettings.enableVsync);
            resetSize();
            if (inGameHasFocus) {
                Borderless.regrab();
            }
        } catch (Exception e) {
            LeanClient.LOG.error("Couldn't toggle fullscreen", e);
        }
    }
}
