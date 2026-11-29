package lean.client.mixin;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import lean.client.feature.Skins;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Notes which skins Mojang marks as slim (the texture's "model" metadata) as they start loading.
 * Hooked on the texture's hash lookup, which loadSkin does for every skin and cape.
 */
@Mixin(SkinManager.class)
public abstract class MixinSkinManager {
    @Redirect(method = "loadSkin(Lcom/mojang/authlib/minecraft/MinecraftProfileTexture;Lcom/mojang/authlib/minecraft/MinecraftProfileTexture$Type;Lnet/minecraft/client/resources/SkinManager$SkinAvailableCallback;)Lnet/minecraft/util/ResourceLocation;",
        at = @At(value = "INVOKE", target = "Lcom/mojang/authlib/minecraft/MinecraftProfileTexture;getHash()Ljava/lang/String;", remap = false))
    private String lean$getHash(MinecraftProfileTexture texture) {
        Skins.noteSkin(texture);
        return texture.getHash();
    }
}
