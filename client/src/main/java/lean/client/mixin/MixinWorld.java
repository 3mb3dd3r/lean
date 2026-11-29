package lean.client.mixin;

import lean.client.feature.Tweaks;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Weather Changer and Time Changer, on your screen only: the server keeps its own weather and time. */
@Mixin(World.class)
public abstract class MixinWorld {
    @Shadow public boolean isRemote;
    @Shadow public float prevRainingStrength;
    @Shadow public float rainingStrength;
    @Shadow public float prevThunderingStrength;
    @Shadow public float thunderingStrength;

    @Redirect(method = "getRainStrength", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/World;prevRainingStrength:F"))
    private float lean$prevRain(World w) {
        return Tweaks.weather && isRemote ? (Tweaks.weatherMode > 0 ? 1f : 0f) : prevRainingStrength;
    }

    @Redirect(method = "getRainStrength", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/World;rainingStrength:F"))
    private float lean$rain(World w) {
        return Tweaks.weather && isRemote ? (Tweaks.weatherMode > 0 ? 1f : 0f) : rainingStrength;
    }

    @Redirect(method = "getWeightedThunderStrength", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/World;prevThunderingStrength:F"))
    private float lean$prevThunder(World w) {
        return Tweaks.weather && isRemote ? (Tweaks.weatherMode == 2 ? 1f : 0f) : prevThunderingStrength;
    }

    @Redirect(method = "getWeightedThunderStrength", require = 0,
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/World;thunderingStrength:F"))
    private float lean$thunder(World w) {
        return Tweaks.weather && isRemote ? (Tweaks.weatherMode == 2 ? 1f : 0f) : thunderingStrength;
    }

    @Redirect(method = "getCelestialAngle", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/storage/WorldInfo;getWorldTime()J"))
    private long lean$time(WorldInfo info) {
        return Tweaks.time && isRemote ? Tweaks.timeTicks : info.getWorldTime();
    }
}
