package lean.client.feature;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.ThreadDownloadImageData;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.util.ResourceLocation;

import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.8 skins on 1.7.10. Vanilla 1.7 cuts every skin down to the old 64x32 layout and draws
 * 4-pixel arms, so slim (Alex) skins get a black strip and the second layer is lost. Lean keeps
 * 64x64 skins whole, remembers which skins Mojang marks as slim, and draws players with such a
 * skin using {@link PlayerModel}. Old 64x32 skins and Steve keep the vanilla model.
 * {@code -Dlean.legacySkins=true} turns this off.
 */
public final class Skins {
    public static final boolean ENABLED = !Boolean.getBoolean("lean.legacySkins");
    /** Dev only: the autotest draws everyone with the vanilla model to compare FPS. */
    public static boolean devVanilla;

    /** Skin textures Mojang marks as slim; written when a skin starts loading. */
    private static final Set<ResourceLocation> SLIM = Collections.newSetFromMap(new ConcurrentHashMap<ResourceLocation, Boolean>());
    /** Whether a skin texture is 64x64 (render thread only). Skin locations are content hashes, so this never changes. */
    private static final Map<ResourceLocation, Boolean> MODERN = new HashMap<ResourceLocation, Boolean>();
    private static Field imageField;
    private static boolean imageFieldLooked;
    private static PlayerModel classic;
    private static PlayerModel slim;

    private Skins() {}

    /** A skin is about to load: note whether it is slim. */
    public static void noteSkin(MinecraftProfileTexture texture) {
        if ("slim".equals(texture.getMetadata("model"))) {
            SLIM.add(new ResourceLocation("skins/" + texture.getHash()));
        }
    }

    /** The model to draw a player with this skin. */
    public static ModelBiped model(ResourceLocation skin, ModelBiped vanilla) {
        if (!ENABLED || devVanilla || skin == null || !isModern(skin)) {
            return vanilla;
        }
        if (SLIM.contains(skin)) {
            if (slim == null) {
                slim = new PlayerModel(true);
            }
            return slim;
        }
        if (classic == null) {
            classic = new PlayerModel(false);
        }
        return classic;
    }

    /** True when the texture bound under this location is a 64x64 skin. */
    public static boolean isModern(ResourceLocation skin) {
        Boolean known = MODERN.get(skin);
        if (known != null) {
            return known;
        }
        ITextureObject texture = Minecraft.getMinecraft().getTextureManager().getTexture(skin);
        if (texture == null) {
            return false;
        }
        if (!(texture instanceof ThreadDownloadImageData)) {
            MODERN.put(skin, Boolean.FALSE);
            return false;
        }
        BufferedImage image = image((ThreadDownloadImageData) texture);
        if (image == null) {
            return false; // still downloading
        }
        boolean modern = image.getWidth() == 64 && image.getHeight() == 64;
        MODERN.put(skin, modern);
        return modern;
    }

    private static BufferedImage image(ThreadDownloadImageData texture) {
        if (!imageFieldLooked) {
            imageFieldLooked = true;
            for (Field f : ThreadDownloadImageData.class.getDeclaredFields()) {
                if (f.getType() == BufferedImage.class) {
                    f.setAccessible(true);
                    imageField = f;
                    break;
                }
            }
        }
        try {
            return imageField != null ? (BufferedImage) imageField.get(texture) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** A downloaded 64x64 skin, prepared the way 1.8 does: base layer opaque, unused overlay cleared. */
    public static BufferedImage modern(BufferedImage in) {
        BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics g = out.getGraphics();
        g.drawImage(in, 0, 0, null);
        g.dispose();
        int[] d = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        opaque(d, 0, 0, 32, 16);
        transparent(d, 32, 0, 64, 32);
        opaque(d, 0, 16, 64, 32);
        transparent(d, 0, 32, 16, 48);
        transparent(d, 16, 32, 40, 48);
        transparent(d, 40, 32, 56, 48);
        transparent(d, 0, 48, 16, 64);
        opaque(d, 16, 48, 48, 64);
        transparent(d, 48, 48, 64, 64);
        return out;
    }

    private static void opaque(int[] d, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                d[y * 64 + x] |= 0xFF000000;
            }
        }
    }

    /** Clears an overlay area that has no see-through pixel at all (old skins filled it in). */
    private static void transparent(int[] d, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if ((d[y * 64 + x] >>> 24) < 128) {
                    return;
                }
            }
        }
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                d[y * 64 + x] &= 0xFFFFFF;
            }
        }
    }
}
