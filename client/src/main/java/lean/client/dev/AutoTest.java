package lean.client.dev;

import lean.client.LeanClient;
import lean.client.feature.WaypointScreen;
import lean.client.gui.ModMenuScreen;
import lean.client.gui.ModSettingsScreen;
import lean.client.mod.Mod;
import lean.client.hud.HudEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import org.lwjgl.opengl.Display;

/**
 * Development check, only active with {@code -Dlean.dev.autotest=true} ({@code gradlew runClient
 * -Pautotest=true}). Opens a flat creative world, sets up something for each feature to show,
 * saves screenshots of the HUD, zoom, the HUD editor and the waypoint list to {@code screenshots/},
 * measures FPS with every feature off and on (uncapped, twice each), then quits.
 */
public final class AutoTest {
    private static final int TIMEOUT_TICKS = 20 * 240;
    /** Splash potions: Healing II, Slowness, Poison. */
    private static final int HEALTH_SPLASH = 16421;
    private static final int SLOWNESS_SPLASH = 16394;
    private static final int POISON_SPLASH = 16388;
    private static final String[] FEATURES = {
        "toggleSprint", "cps", "coords", "potCounter", "itemCounter", "armorStatus", "potionEffects",
        "keystrokes", "fps", "ping", "fullbright", "zoom", "waypoints"};
    private static final String[] ORIGINAL = {"toggleSprint", "cps", "coords", "potCounter", "waypoints"};
    /** FPS is measured for each set, twice over; each phase this long, the first second not counted. */
    private static final String[][] SETS = {
        {},
        ORIGINAL,
        concat(ORIGINAL, "armorStatus"),
        concat(ORIGINAL, "keystrokes"),
        concat(ORIGINAL, "itemCounter", "potionEffects", "fps", "ping", "fullbright", "zoom"),
        FEATURES,
        FEATURES,
        ORIGINAL,
        FEATURES};
    private static final String[] SET_NAMES = {"none", "original five", "+ armor status", "+ keystrokes", "+ text features", "all",
        "all, styled (box, border, brackets, scale, one rainbow)", "original five, uncached", "all, uncached"};
    /** The set drawn with every look option on. */
    private static final int STYLED = 6;
    /** Sets drawn without the display-list cache, for comparison. */
    private static final int FIRST_UNCACHED = 7;
    private static final int PHASE = 20 * 5;
    private static final int PERF_START = 160;

    private final LeanClient client;
    private int ticks;
    private int inWorld;
    private boolean worldRequested;
    private long phaseFrames;
    private long phaseStart;
    private long phaseNanos;
    private final double[] fps = new double[SETS.length * 2];
    private final double[] micros = new double[SETS.length * 2];
    private final long[] perElement = new long[16];
    private long allFrames;

    public AutoTest(LeanClient client) {
        this.client = client;
        client.mc().gameSettings.pauseOnLostFocus = false;
        LeanClient.LOG.info("Autotest enabled");
    }

    public void tick() {
        Minecraft mc = client.mc();
        if (++ticks > TIMEOUT_TICKS) {
            LeanClient.LOG.error("Autotest timed out");
            mc.shutdown();
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null) {
            if (!worldRequested && mc.currentScreen instanceof GuiMainMenu) {
                worldRequested = true;
                LeanClient.LOG.info("Autotest: opening a flat creative world");
                // The renamed game jar has no nested-class info, so the enum is named by its class file.
                mc.launchIntegratedServer("lean-autotest", "Lean autotest",
                    new WorldSettings(1L, net.minecraft.world.WorldSettings$GameType.CREATIVE, false, false, WorldType.FLAT));
            }
            return;
        }
        inWorld++;
        if (inWorld == 40) {
            setUp(mc);
        } else if (inWorld == 60) {
            // The logging config must drop messages containing ${...} (Log4Shell). If the next line
            // shows up in the log with the Java version filled in, the filter is not active.
            LeanClient.LOG.info("Autotest lookup check ${sys:java.version}");
            LeanClient.LOG.info("Autotest lookup check done");
        } else if (inWorld == 90) {
            for (int i = 0; i < 9; i++) {
                client.cps().click(true);
            }
            for (int i = 0; i < 4; i++) {
                client.cps().click(false);
            }
        } else if (inWorld == 95) {
            screenshot(mc, "autotest-hud.png");
            client.zoom().forced = true;
        } else if (inWorld == 100) {
            screenshot(mc, "autotest-zoom.png");
            client.zoom().forced = false;
            mc.displayGuiScreen(new HudEditorScreen(client));
        } else if (inWorld == 120) {
            screenshot(mc, "autotest-hud-editor.png");
            mc.displayGuiScreen(new ModMenuScreen(client));
        } else if (inWorld == 128) {
            screenshot(mc, "autotest-mod-menu.png");
            mc.displayGuiScreen(new ModSettingsScreen(client, mod("armorStatus"), null));
        } else if (inWorld == 136) {
            screenshot(mc, "autotest-mod-settings.png");
            mc.displayGuiScreen(new WaypointScreen(client));
        } else if (inWorld == 144) {
            screenshot(mc, "autotest-waypoints.png");
            mc.displayGuiScreen(null);
            styled(true);
        } else if (inWorld == 152) {
            screenshot(mc, "autotest-styled.png");
            styled(false);
        } else if (FULLSCREEN_TEST && inWorld >= 153) {
            fullscreen(mc);
        } else if (SKIN_TEST && inWorld >= 153) {
            skins(mc);
        } else if (MODS_TEST && inWorld >= 153) {
            mods(mc);
        } else if (BADGE_TEST && inWorld >= 153) {
            badges(mc);
        } else if (inWorld >= PERF_START) {
            perf(mc);
        }
    }

    /** -Dlean.autotest.fullscreen=true: F11 on, FPS for 5 seconds, F11 off, then quit (no perf sets). */
    private static final boolean FULLSCREEN_TEST = Boolean.getBoolean("lean.autotest.fullscreen");
    private long fsFrames;
    private long fsStart;

    private void fullscreen(Minecraft mc) {
        int t = inWorld - 153;
        if (t == 0) {
            logWindow(mc, "before F11");
            mc.toggleFullscreen();
            logWindow(mc, "after F11");
        } else if (t == 40) {
            fsFrames = client.frames;
            fsStart = System.nanoTime();
        } else if (t == 140) {
            long frames = client.frames - fsFrames;
            LeanClient.LOG.info("Autotest fullscreen FPS: {}", String.format("%.0f", frames * 1e9 / (System.nanoTime() - fsStart)));
            screenshot(mc, "autotest-fullscreen.png");
            logWindow(mc, "fullscreen");
        } else if (t == 145) {
            mc.toggleFullscreen();
            logWindow(mc, "after second F11");
        } else if (t == 165) {
            logWindow(mc, "windowed");
            mc.shutdown();
        }
    }

    /**
     * -Dlean.autotest.skins=true: three players in front (slim 64x64, classic 64x64, old 64x32
     * skins made up here), screenshots of them and of your own slim arm, FPS with the 1.8 models
     * against the vanilla model, then the Escape menu's HUD Adjuster button and Right Shift. Quits.
     */
    private static final boolean SKIN_TEST = Boolean.getBoolean("lean.autotest.skins");
    /** Warm-up, then 1.8 models and vanilla model in turn, three rounds each. */
    private static final int SKIN_PHASES = 7;
    private final double[] skinFps = new double[SKIN_PHASES];

    private void skins(Minecraft mc) {
        int t = inWorld - 153;
        int end = 30 + SKIN_PHASES * PHASE;
        if (t == 0) {
            mc.gameSettings.enableVsync = false;
            Display.setVSyncEnabled(false);
            mc.gameSettings.limitFramerate = 260;
            net.minecraft.util.ResourceLocation slim = SkinFixtures.register(mc, "slim");
            net.minecraft.util.ResourceLocation classic = SkinFixtures.register(mc, "classic");
            net.minecraft.util.ResourceLocation legacy = SkinFixtures.register(mc, "legacy");
            SkinFixtures.spawn(mc, -1.4, slim, -101);
            SkinFixtures.spawn(mc, 0.0, classic, -102);
            SkinFixtures.spawn(mc, 1.4, legacy, -103);
            mc.thePlayer.rotationPitch = 10f;
        } else if (t == 20) {
            screenshot(mc, "autotest-skins.png");
        } else if (t >= 30 && t < end) {
            int phase = (t - 30) / PHASE;
            int inPhase = (t - 30) % PHASE;
            if (inPhase == 0) {
                lean.client.feature.Skins.devVanilla = phase % 2 == 0 && phase > 0;
            } else if (inPhase == 20) {
                fsFrames = client.frames;
                fsStart = System.nanoTime();
            } else if (inPhase == PHASE - 1) {
                skinFps[phase] = (client.frames - fsFrames) * 1e9 / (System.nanoTime() - fsStart);
            }
        } else if (t == end) {
            lean.client.feature.Skins.devVanilla = false;
            LeanClient.LOG.info("Autotest skins FPS (warm-up {}): 1.8 models {} {} {}, vanilla model {} {} {}; averages {} and {}",
                Math.round(skinFps[0]), Math.round(skinFps[1]), Math.round(skinFps[3]), Math.round(skinFps[5]),
                Math.round(skinFps[2]), Math.round(skinFps[4]), Math.round(skinFps[6]),
                Math.round((skinFps[1] + skinFps[3] + skinFps[5]) / 3), Math.round((skinFps[2] + skinFps[4] + skinFps[6]) / 3));
            mc.thePlayer.onSkinAvailable(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN,
                new net.minecraft.util.ResourceLocation("skins/leantestslim"));
            mc.thePlayer.inventory.mainInventory[1] = null;
            mc.thePlayer.inventory.currentItem = 1;
            mc.thePlayer.rotationPitch = 0f;
        } else if (t == end + 10) {
            screenshot(mc, "autotest-skins-arm.png");
            mc.thePlayer.inventory.currentItem = 0;
            mc.displayGuiScreen(new net.minecraft.client.gui.GuiIngameMenu());
        } else if (t == end + 16) {
            screenshot(mc, "autotest-pause-menu.png");
            SkinFixtures.clickButton(mc, mc.currentScreen, 0x4C45);
        } else if (t == end + 18) {
            LeanClient.LOG.info("Autotest HUD Adjuster button: {}", mc.currentScreen instanceof HudEditorScreen ? "PASS, editor open" : "FAIL, screen " + mc.currentScreen);
            mc.displayGuiScreen(null);
        } else if (t == end + 22) {
            // The real key path: the key binding hook, then the game hands the same key to the open screen.
            net.minecraft.client.settings.KeyBinding.onTick(org.lwjgl.input.Keyboard.KEY_RSHIFT);
            if (mc.currentScreen != null) {
                SkinFixtures.typeKey(mc.currentScreen, org.lwjgl.input.Keyboard.KEY_RSHIFT);
            }
        } else if (t == end + 25) {
            LeanClient.LOG.info("Autotest Right Shift: {}", mc.currentScreen instanceof HudEditorScreen ? "PASS, editor open" : "FAIL, screen " + mc.currentScreen);
            screenshot(mc, "autotest-rshift.png");
            SkinFixtures.typeKey(mc.currentScreen, org.lwjgl.input.Keyboard.KEY_RSHIFT);
        } else if (t == end + 27) {
            LeanClient.LOG.info("Autotest Right Shift again: {}", mc.currentScreen == null ? "PASS, editor closed" : "FAIL, screen " + mc.currentScreen);
            mc.shutdown();
        }
    }

    /**
     * -Dlean.autotest.mods=true: every mod added in the second set turned on, with something for
     * each to show (players, lit TNT, dropped items, a sidebar, repeated chat), screenshots of it,
     * of F3 and of the menu tabs, then FPS with them off and on in turns. Quits.
     */
    private static final boolean MODS_TEST = Boolean.getBoolean("lean.autotest.mods");
    private static final String[] NEW_MODS = {"compass", "saturation", "clock", "memory", "serverAddress", "playtime",
        "stopwatch", "packDisplay", "scoreboard", "cooldowns", "combo", "reach", "hitColor", "crosshair", "hurtCam",
        "teamView", "blockOutline", "nametags", "glint", "shinyPots", "menuBlur", "particles", "weather", "time",
        "tntTimer", "itemPhysics", "items2d", "chat", "hitboxes", "chunkBorders", "healthBars", "minimap"};
    /** Mods that change what the world draws (fewer particles, no rain...): left out of the FPS turns. */
    private static final java.util.List<String> SCENE_CHANGERS = java.util.Arrays.asList("weather", "time", "particles", "items2d", "itemPhysics");
    private static final int MOD_PHASES = 7;
    private final double[] modFps = new double[MOD_PHASES];
    private net.minecraft.entity.player.EntityPlayer hurtDummy;

    private void newMods(boolean on) {
        for (String id : NEW_MODS) {
            client.profile().setFlag(id, "enabled", on);
        }
    }

    private void mods(Minecraft mc) {
        int t = inWorld - 153;
        int perf = 70;
        if (hurtDummy != null) {
            hurtDummy.hurtTime = 6;
            hurtDummy.maxHurtTime = 10;
        }
        if (t == 0) {
            mc.gameSettings.enableVsync = false;
            Display.setVSyncEnabled(false);
            mc.gameSettings.limitFramerate = 260;
            hurtDummy = SkinFixtures.spawnSet(mc);
            SkinFixtures.world(mc);
            newMods(true);
            for (int i = 0; i < 3; i++) {
                mc.ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.ChatComponentText("Buy ranks at store.example.net"));
            }
            mc.ingameGUI.getChatGUI().printChatMessage(new net.minecraft.util.ChatComponentText("gg"));
            mc.thePlayer.rotationPitch = 12f;
        } else if (t == 40) {
            screenshot(mc, "autotest-mods.png");
            mc.gameSettings.showDebugInfo = true;
        } else if (t == 44) {
            screenshot(mc, "autotest-f3.png");
            mc.gameSettings.showDebugInfo = false;
            lean.client.gui.ModMenuScreen.setTab("Sketchy");
            mc.displayGuiScreen(new ModMenuScreen(client));
        } else if (t == 52) {
            screenshot(mc, "autotest-menu-sketchy.png");
            lean.client.gui.ModMenuScreen.setTab("PvP");
            mc.displayGuiScreen(new ModMenuScreen(client));
        } else if (t == 58) {
            screenshot(mc, "autotest-menu-pvp.png");
            lean.client.gui.ModMenuScreen.setTab("All");
            mc.displayGuiScreen(null);
        } else if (t >= perf && t < perf + MOD_PHASES * PHASE) {
            int phase = (t - perf) / PHASE;
            int inPhase = (t - perf) % PHASE;
            if (inPhase == 0) {
                // off, on, off, on, off, on, then "on" with motion blur. Scene changers stay off.
                boolean on = phase % 2 == 1 || phase == 6;
                for (String id : NEW_MODS) {
                    client.profile().setFlag(id, "enabled", on && !SCENE_CHANGERS.contains(id));
                }
                client.profile().setFlag("motionBlur", "enabled", phase == 6);
            } else if (inPhase == 20) {
                fsFrames = client.frames;
                fsStart = System.nanoTime();
            } else if (inPhase == PHASE - 1) {
                modFps[phase] = (client.frames - fsFrames) * 1e9 / (System.nanoTime() - fsStart);
            }
        } else if (t == perf + MOD_PHASES * PHASE) {
            LeanClient.LOG.info("Autotest new mods FPS: off {} {} {} (avg {}), on {} {} {} (avg {}), on + motion blur {}; Lean draw {} us/frame",
                Math.round(modFps[0]), Math.round(modFps[2]), Math.round(modFps[4]), Math.round((modFps[0] + modFps[2] + modFps[4]) / 3),
                Math.round(modFps[1]), Math.round(modFps[3]), Math.round(modFps[5]), Math.round((modFps[1] + modFps[3] + modFps[5]) / 3),
                Math.round(modFps[6]), String.format("%.0f", client.drawNanos / 1000.0 / Math.max(1, client.frames)));
            mc.shutdown();
        }
    }

    /**
     * -Dlean.autotest.badges=true -Dlean.badges.url=http://127.0.0.1:8787: three players ahead (the
     * left one sneaking) and in the tab list, against a local badge service (wrangler dev with
     * DEV_TRUST_NAMES) where a script keeps Test101 and Test102 online. Test104, on the right, has the
     * UUID of a real Lunar Client account, so Lunar Badge (on for this test, against Lunar's real
     * API) gives it the moon. Screenshots of the name tags and the tab list, then FPS with Lunar
     * Badge off and on in turns (Lean Badge stays on). Quits.
     */
    private static final boolean BADGE_TEST = Boolean.getBoolean("lean.autotest.badges");
    private static final int BADGE_PHASE = 20 * 5;
    private static final int BADGE_PHASES = 12;
    private final double[] badgeFps = new double[BADGE_PHASES];

    private static boolean badgeOn(int phase) {
        return (phase + 1) / 2 % 2 == 1;
    }

    private void badges(Minecraft mc) {
        int t = inWorld - 153;
        int perf = 200;
        net.minecraft.client.settings.KeyBinding tab = mc.gameSettings.keyBindPlayerList;
        if (t == 0) {
            mc.gameSettings.enableVsync = false;
            Display.setVSyncEnabled(false);
            mc.gameSettings.limitFramerate = 260;
            lean.client.feature.Badges.devTest = true;
            SkinFixtures.spawnSet(mc);
            mc.theWorld.getEntityByID(-101).setSneaking(true);
            client.profile().setFlag("lunarBadge", "enabled", true);
            net.minecraft.client.entity.EntityOtherPlayerMP lunar = new net.minecraft.client.entity.EntityOtherPlayerMP(mc.theWorld,
                new com.mojang.authlib.GameProfile(java.util.UUID.fromString("0be6bd15-521d-4203-8379-9663d62af41a"), "Test104"));
            lunar.setPositionAndRotation(mc.thePlayer.posX + 2.8, mc.thePlayer.boundingBox.minY, mc.thePlayer.posZ + 3.0, 180f, 0f);
            lunar.rotationYawHead = lunar.prevRotationYawHead = lunar.renderYawOffset = lunar.prevRenderYawOffset = 180f;
            mc.theWorld.addEntityToWorld(-104, lunar);
            for (int i = 101; i <= 104; i++) {
                @SuppressWarnings("unchecked")
                java.util.List<Object> list = mc.getNetHandler().playerInfoList;
                list.add(new net.minecraft.client.gui.GuiPlayerInfo("Test" + i));
            }
            client.profile().setFlag("nametags", "enabled", true); // your own name tag in F5 too
            mc.thePlayer.rotationPitch = 12f;
        } else if (t == 160) {
            LeanClient.LOG.info("Autotest badges: Test101 {}, Test102 {}, Test103 {}, Dev {}",
                lean.client.feature.Badges.has("Test101"), lean.client.feature.Badges.has("Test102"),
                lean.client.feature.Badges.has("Test103"), lean.client.feature.Badges.has("Dev"));
            LeanClient.LOG.info("Autotest Lunar badges: Test101 {}, Test103 {}, Test104 {}",
                lean.client.feature.LunarBadges.has("Test101"), lean.client.feature.LunarBadges.has("Test103"),
                lean.client.feature.LunarBadges.has("Test104"));
            screenshot(mc, "autotest-badges.png");
            net.minecraft.client.settings.KeyBinding.setKeyBindState(tab.getKeyCode(), true);
        } else if (t == 164) {
            screenshot(mc, "autotest-badges-tab.png");
            net.minecraft.client.settings.KeyBinding.setKeyBindState(tab.getKeyCode(), false);
            mc.gameSettings.thirdPersonView = 2;
        } else if (t == 170) {
            screenshot(mc, "autotest-badges-own.png");
            mc.gameSettings.thirdPersonView = 0;
        } else if (t >= perf && t < perf + BADGE_PHASES * BADGE_PHASE) {
            // Lunar Badge off, on, on, off, off, on, ... (so neither side always goes first, and slow
            // drift cancels). Answers are kept, so turning it on asks nothing new.
            int phase = (t - perf) / BADGE_PHASE;
            int inPhase = (t - perf) % BADGE_PHASE;
            if (inPhase == 0) {
                client.profile().setFlag("lunarBadge", "enabled", badgeOn(phase));
            } else if (inPhase == 40) {
                fsFrames = client.frames;
                fsStart = System.nanoTime();
            } else if (inPhase == BADGE_PHASE - 1) {
                badgeFps[phase] = (client.frames - fsFrames) * 1e9 / (System.nanoTime() - fsStart);
                LeanClient.LOG.info("Autotest badges phase {}: moon on Test104 = {}", phase, lean.client.feature.LunarBadges.has("Test104"));
            }
        } else if (t == perf + BADGE_PHASES * BADGE_PHASE) {
            StringBuilder off = new StringBuilder();
            StringBuilder on = new StringBuilder();
            double offSum = 0;
            double onSum = 0;
            for (int i = 0; i < BADGE_PHASES; i++) {
                (badgeOn(i) ? on : off).append(Math.round(badgeFps[i])).append(' ');
                if (badgeOn(i)) {
                    onSum += badgeFps[i];
                } else {
                    offSum += badgeFps[i];
                }
            }
            LeanClient.LOG.info("Autotest badges FPS: off {}(avg {}), on {}(avg {})",
                off, Math.round(offSum / (BADGE_PHASES / 2)), on, Math.round(onSum / (BADGE_PHASES / 2)));
            mc.shutdown();
        }
    }

    private static void logWindow(Minecraft mc, String when) {
        LeanClient.LOG.info("Autotest window {}: fullscreen={} exclusive={} at {},{} size {}x{} game {}x{} grabbed={}",
            when, mc.isFullScreen(), org.lwjgl.opengl.Display.isFullscreen(), org.lwjgl.opengl.Display.getX(),
            org.lwjgl.opengl.Display.getY(), org.lwjgl.opengl.Display.getWidth(), org.lwjgl.opengl.Display.getHeight(),
            mc.displayWidth, mc.displayHeight, org.lwjgl.input.Mouse.isGrabbed());
    }

    private void setUp(Minecraft mc) {
        for (String feature : FEATURES) {
            client.profile().setFlag(feature, "enabled", true);
        }
        ItemStack[] inv = mc.thePlayer.inventory.mainInventory;
        inv[0] = new ItemStack(Items.diamond_sword);
        mc.thePlayer.inventory.currentItem = 0;
        for (int slot = 1; slot <= 6; slot++) {
            inv[slot] = new ItemStack(Items.potionitem, 1, HEALTH_SPLASH);
        }
        inv[7] = new ItemStack(Items.golden_apple, 6);
        inv[8] = new ItemStack(Items.ender_pearl, 16);
        inv[9] = new ItemStack(Items.potionitem, 1, SLOWNESS_SPLASH);
        inv[10] = new ItemStack(Items.potionitem, 1, POISON_SPLASH);
        ItemStack[] armor = {
            new ItemStack(Items.diamond_boots), new ItemStack(Items.diamond_leggings),
            new ItemStack(Items.diamond_chestplate), new ItemStack(Items.diamond_helmet)};
        armor[0].setMetadata(380); // nearly broken boots show red
        armor[3].setMetadata(200);
        System.arraycopy(armor, 0, mc.thePlayer.inventory.armorInventory, 0, 4);
        mc.thePlayer.addPotionEffect(new PotionEffect(Potion.moveSpeed.id, 20 * 90, 1));
        mc.thePlayer.addPotionEffect(new PotionEffect(Potion.fireResistance.id, 20 * 460, 0));
        if (client.waypoints().list(mc).isEmpty()) {
            int x = MathHelper.floor_double(mc.thePlayer.posX);
            int y = MathHelper.floor_double(mc.thePlayer.boundingBox.minY);
            int z = MathHelper.floor_double(mc.thePlayer.posZ);
            client.waypoints().addAt(mc, x + 3, y, z + 30);
        }
        mc.thePlayer.rotationYaw = 0f;
        mc.thePlayer.rotationPitch = 0f;
        if (!client.toggleSprint().isToggled()) {
            client.toggleSprint().onSprintKey();
        }
    }

    /** Runs each feature set twice, uncapped, and logs the FPS of each. */
    private void perf(Minecraft mc) {
        int t = inWorld - PERF_START;
        int phase = t / PHASE;
        int inPhase = t % PHASE;
        if (t == 0) {
            mc.gameSettings.enableVsync = false;
            Display.setVSyncEnabled(false);
            mc.gameSettings.limitFramerate = 260; // the slider's "Unlimited"
        }
        if (phase >= fps.length) {
            StringBuilder per = new StringBuilder();
            for (int i = 0; i < client.hud().size(); i++) {
                per.append(client.hud().get(i).id()).append(' ').append(String.format("%.1f", perElement[i] / 1000.0 / Math.max(allFrames, 1))).append("  ");
            }
            LeanClient.LOG.info("Autotest per element, all on and cached (us per frame): {}", per);
            for (int i = 0; i < SETS.length; i++) {
                LeanClient.LOG.info("Autotest {}: Lean draws in {} and {} us per frame (FPS {} and {})", SET_NAMES[i],
                    String.format("%.1f", micros[i]), String.format("%.1f", micros[i + SETS.length]),
                    Math.round(fps[i]), Math.round(fps[i + SETS.length]));
            }
            LeanClient.LOG.info("Autotest finished");
            mc.shutdown();
            return;
        }
        if (inPhase == 0) {
            for (String feature : FEATURES) {
                client.profile().setFlag(feature, "enabled", false);
            }
            for (String feature : SETS[phase % SETS.length]) {
                client.profile().setFlag(feature, "enabled", true);
            }
            lean.client.hud.GlCache.disabled = phase % SETS.length >= FIRST_UNCACHED;
            styled(phase % SETS.length == STYLED);
            // Per-element times are collected in the cached "all" phases.
            lean.client.hud.HudRenderer.timings = phase % SETS.length == 5 ? perElement : null;
        } else if (inPhase == 20) {
            phaseFrames = client.frames;
            phaseNanos = client.drawNanos;
            phaseStart = System.nanoTime();
        } else if (inPhase == PHASE - 1) {
            long frames = client.frames - phaseFrames;
            fps[phase] = frames * 1e9 / (System.nanoTime() - phaseStart);
            micros[phase] = (client.drawNanos - phaseNanos) / 1000.0 / Math.max(frames, 1);
            if (phase % SETS.length == 5) {
                allFrames += frames;
            }
        }
    }

    private Mod mod(String id) {
        for (Mod m : client.mods()) {
            if (m.id.equals(id)) {
                return m;
            }
        }
        throw new IllegalStateException("no mod " + id);
    }

    /** Every look option on for every HUD element (and a rainbow on CPS), or all back to default. */
    private void styled(boolean on) {
        lean.client.Profile p = client.profile();
        for (lean.client.hud.HudElement e : client.hud()) {
            String id = e.id();
            if (on) {
                p.setFlag(id, "background", true);
                p.setFlag(id, "border", true);
                p.setNumber(id, "scale", 1.1f);
                p.setText(id, "brackets", "square");
            } else {
                for (String k : new String[] {"background", "border", "scale", "brackets", "textColorChroma"}) {
                    p.remove(id, k);
                }
            }
        }
        if (on) {
            p.setFlag("cps", "textColorChroma", true);
        }
    }

    private static String[] concat(String[] a, String... b) {
        String[] out = new String[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static void screenshot(Minecraft mc, String name) {
        ScreenShotHelper.saveScreenshot(mc.mcDataDir, name, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        LeanClient.LOG.info("Autotest screenshot saved: screenshots/{}", name);
    }
}
