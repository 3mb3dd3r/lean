package lean.client.dev;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import lean.client.LeanClient;
import lean.client.feature.Skins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.ImageBufferDownload;
import net.minecraft.client.renderer.ThreadDownloadImageData;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Dev only: made-up skins and players for the autotest's skin check. */
final class SkinFixtures {
    private SkinFixtures() {}

    /** Writes a test skin ("slim", "classic" or "legacy") and loads it the way a downloaded skin loads. */
    static ResourceLocation register(Minecraft mc, String kind) {
        boolean legacy = kind.equals("legacy");
        boolean slim = kind.equals("slim");
        BufferedImage img = new BufferedImage(64, legacy ? 32 : 64, BufferedImage.TYPE_INT_ARGB);
        box(img, 0, 0, 8, 8, 8, 0xFFE0B090);                  // head
        box(img, 16, 16, 8, 12, 4, 0xFF3050D0);               // body: blue
        box(img, 0, 16, 4, 12, 4, 0xFF505050);                // right leg: grey
        box(img, 40, 16, slim ? 3 : 4, 12, 4, 0xFFE0C020);    // right arm: yellow
        if (!legacy) {
            box(img, 16, 48, 4, 12, 4, 0xFF9030C0);           // left leg: purple
            box(img, 32, 48, slim ? 3 : 4, 12, 4, 0xFFE07020); // left arm: orange
            cuff(img, 40, 32, slim ? 3 : 4, 0xFF20C040);      // sleeves: green cuffs
            cuff(img, 48, 48, slim ? 3 : 4, 0xFF20C040);
            cuff(img, 16, 32, 8, 0xFFFFFFFF);                 // jacket: white hem
            cuff(img, 0, 32, 4, 0xFF20C0C0);                  // pants: cyan cuffs
            cuff(img, 0, 48, 4, 0xFF20C0C0);
        }
        File file = new File(mc.mcDataDir, "lean-test-skin-" + kind + ".png");
        try {
            ImageIO.write(img, "png", file);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        String url = "http://localhost/leantest" + kind;
        if (slim) {
            Skins.noteSkin(new MinecraftProfileTexture(url, Collections.singletonMap("model", "slim")));
        }
        ResourceLocation loc = new ResourceLocation("skins/leantest" + kind);
        mc.getTextureManager().loadTexture(loc, new ThreadDownloadImageData(file, url, AbstractClientPlayer.locationStevePng, new ImageBufferDownload()));
        LeanClient.LOG.info("Autotest skin {}: 64x64 model {}", kind, Skins.isModern(loc));
        return loc;
    }

    /** A player standing 3 blocks ahead, facing you, holding a sword. */
    static void spawn(Minecraft mc, double dx, ResourceLocation skin, int id) {
        EntityOtherPlayerMP p = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(UUID.randomUUID(), "Test" + (-id)));
        double y = mc.thePlayer.boundingBox.minY;
        p.setPositionAndRotation(mc.thePlayer.posX + dx, y, mc.thePlayer.posZ + 3.0, 180f, 0f);
        p.rotationYawHead = 180f;
        p.prevRotationYawHead = 180f;
        p.renderYawOffset = 180f;
        p.prevRenderYawOffset = 180f;
        p.inventory.mainInventory[0] = new ItemStack(Items.diamond_sword);
        p.inventory.currentItem = 0;
        p.onSkinAvailable(MinecraftProfileTexture.Type.SKIN, skin);
        mc.theWorld.addEntityToWorld(id, p);
    }

    /** Three players ahead; the middle one is on a green-named team. Returns the left one (kept "hurt"). */
    static net.minecraft.entity.player.EntityPlayer spawnSet(Minecraft mc) {
        ResourceLocation slim = register(mc, "slim");
        ResourceLocation classic = register(mc, "classic");
        ResourceLocation legacy = register(mc, "legacy");
        spawn(mc, -1.4, slim, -101);
        spawn(mc, 0.0, classic, -102);
        spawn(mc, 1.4, legacy, -103);
        net.minecraft.scoreboard.Scoreboard board = mc.theWorld.getScoreboard();
        net.minecraft.scoreboard.ScorePlayerTeam team = board.createTeam("leangreen");
        team.setNamePrefix("§a");
        board.func_151392_a("Test102", "leangreen");
        EntityOtherPlayerMP hurt = (EntityOtherPlayerMP) mc.theWorld.getEntityByID(-103);
        hurt.inventory.armorInventory[2] = new ItemStack(Items.diamond_chestplate);
        hurt.inventory.armorInventory[2].addEnchantment(net.minecraft.enchantment.Enchantment.protection, 1);
        return hurt;
    }

    /** A lit TNT, dropped items and a sidebar. */
    static void world(Minecraft mc) {
        double x = mc.thePlayer.posX;
        double y = mc.thePlayer.boundingBox.minY;
        double z = mc.thePlayer.posZ;
        net.minecraft.entity.item.EntityTNTPrimed tnt = new net.minecraft.entity.item.EntityTNTPrimed(mc.theWorld, x + 3.0, y, z + 5.0, null);
        tnt.fuse = 1000;
        mc.theWorld.addEntityToWorld(-110, tnt);
        ItemStack[] drops = {new ItemStack(Items.diamond_sword), new ItemStack(Items.ender_pearl, 3),
            new ItemStack(Items.potionitem, 1, 16421), new ItemStack(Items.golden_apple, 2)};
        drops[0].addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 1);
        for (int i = 0; i < drops.length; i++) {
            net.minecraft.entity.item.EntityItem item = new net.minecraft.entity.item.EntityItem(mc.theWorld, x - 1.5 + i, y + 0.5, z + 1.8, drops[i]);
            item.motionX = item.motionY = item.motionZ = 0;
            mc.theWorld.addEntityToWorld(-120 - i, item);
        }
        net.minecraft.scoreboard.Scoreboard board = mc.theWorld.getScoreboard();
        net.minecraft.scoreboard.ScoreObjective o = board.addScoreObjective("leanhcf", net.minecraft.scoreboard.IScoreObjectiveCriteria.DUMMY);
        o.setDisplayName("§6§lHCF §7| §fMap 1");
        board.setObjectiveInDisplaySlot(1, o);
        String[] rows = {"§eKills: §f3", "§eClass: §fBard", "§eEnergy: §f87", "§7store.example.net"};
        for (int i = 0; i < rows.length; i++) {
            board.getValueFromObjective(rows[i], o).setScorePoints(rows.length - i);
        }
    }

    /** Fills every face of a model box laid out at (u, v) on the skin. */
    private static void box(BufferedImage img, int u, int v, int w, int h, int d, int argb) {
        fill(img, u + d, v, 2 * w, d, argb);
        fill(img, u, v + d, 2 * (d + w), h, argb);
    }

    /** Colors the bottom 3 rows of a 12-high overlay box's sides. */
    private static void cuff(BufferedImage img, int u, int v, int w, int argb) {
        fill(img, u, v + 4 + 9, 2 * (4 + w), 3, argb);
    }

    private static void fill(BufferedImage img, int x, int y, int w, int h, int argb) {
        for (int j = y; j < y + h; j++) {
            for (int i = x; i < x + w; i++) {
                img.setRGB(i, j, argb);
            }
        }
    }

    /**
     * Presses a button the way a click does: the button's own hit test, then the screen's
     * actionPerformed. The dev game runs with obfuscated names, so members are found by type.
     */
    @SuppressWarnings("unchecked")
    static void clickButton(Minecraft mc, GuiScreen screen, int id) {
        try {
            for (Field f : GuiScreen.class.getDeclaredFields()) {
                if (f.getType() != List.class) {
                    continue;
                }
                f.setAccessible(true);
                for (Object o : (List<Object>) f.get(screen)) {
                    if (o instanceof GuiButton && ((GuiButton) o).id == id) {
                        GuiButton b = (GuiButton) o;
                        if (!b.mousePressed(mc, b.xPosition + 10, b.yPosition + 5)) {
                            LeanClient.LOG.error("Autotest: button {} did not take the click", id);
                            return;
                        }
                        Method action = method(screen.getClass(), GuiButton.class);
                        action.setAccessible(true);
                        action.invoke(screen, b);
                        return;
                    }
                }
            }
            LeanClient.LOG.error("Autotest: no button {} on {}", id, screen);
        } catch (Exception e) {
            LeanClient.LOG.error("Autotest: click failed", e);
        }
    }

    static void typeKey(GuiScreen screen, int key) {
        if (screen == null) {
            return;
        }
        try {
            Method m = method(screen.getClass(), char.class, int.class);
            m.setAccessible(true);
            m.invoke(screen, (char) 0, key);
        } catch (Exception e) {
            LeanClient.LOG.error("Autotest: key failed", e);
        }
    }

    /** The class's own method taking exactly these parameters. */
    private static Method method(Class<?> c, Class<?>... params) throws NoSuchMethodException {
        for (Method m : c.getDeclaredMethods()) {
            if (java.util.Arrays.equals(m.getParameterTypes(), params)) {
                return m;
            }
        }
        throw new NoSuchMethodException(c + " " + java.util.Arrays.toString(params));
    }
}
