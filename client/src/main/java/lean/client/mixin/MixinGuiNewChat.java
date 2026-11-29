package lean.client.mixin;

import lean.client.feature.ChatTweaks;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chat: longer history, timestamps, stacking repeats, filters and background opacity. */
@Mixin(GuiNewChat.class)
public abstract class MixinGuiNewChat {
    @Inject(method = "printChatMessage", at = @At("HEAD"), cancellable = true, require = 0)
    private void lean$print(IChatComponent message, CallbackInfo ci) {
        if (ChatTweaks.print((GuiNewChat) (Object) this, message)) {
            ci.cancel();
        }
    }

    @ModifyConstant(method = "setChatLine", constant = @Constant(intValue = 100), require = 0)
    private int lean$history(int lines) {
        return ChatTweaks.history(lines);
    }

    @Redirect(method = "drawChat", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiNewChat;drawRect(IIIII)V"))
    private void lean$background(int x0, int y0, int x1, int y1, int color) {
        Gui.drawRect(x0, y0, x1, y1, ChatTweaks.background(color));
    }
}
