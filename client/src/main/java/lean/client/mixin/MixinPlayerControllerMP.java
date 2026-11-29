package lean.client.mixin;

import lean.client.LeanClient;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Your attacks, for Combo Counter and Reach Display. */
@Mixin(PlayerControllerMP.class)
public abstract class MixinPlayerControllerMP {
    @Inject(method = "attackEntity", at = @At("HEAD"), require = 0)
    private void lean$attack(EntityPlayer player, Entity target, CallbackInfo ci) {
        LeanClient.get().onAttack(target);
    }
}
