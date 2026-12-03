package lean.client;

import lean.client.dev.AutoTest;
import lean.client.feature.ArmorStatus;
import lean.client.feature.Badges;
import lean.client.feature.LunarBadges;
import lean.client.feature.Blur;
import lean.client.feature.Combat;
import lean.client.feature.Compass;
import lean.client.feature.Freelook;
import lean.client.feature.InfoElements;
import lean.client.feature.Minimap;
import lean.client.feature.Sidebar;
import lean.client.feature.Tweaks;
import lean.client.feature.WorldDraw;
import lean.client.feature.Coords;
import lean.client.feature.CpsCounter;
import lean.client.feature.Fps;
import lean.client.feature.Fullbright;
import lean.client.feature.InventoryCounts;
import lean.client.feature.ItemCounter;
import lean.client.feature.Keystrokes;
import lean.client.feature.Ping;
import lean.client.feature.PotCounter;
import lean.client.feature.PotionEffects;
import lean.client.feature.ToggleSprint;
import lean.client.feature.Zoom;
import lean.client.feature.WaypointScreen;
import lean.client.feature.Waypoints;
import lean.client.gui.ModMenuScreen;
import lean.client.gui.ModSettingsScreen;
import lean.client.hud.HudEditorScreen;
import lean.client.mod.Mod;
import lean.client.mod.Mods;
import lean.client.hud.GlCache;
import lean.client.hud.HudElement;
import lean.client.hud.HudRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Ties the features to the game. The Mixin hooks in {@code lean.client.mixin} call into this
 * class; everything runs on the game's main thread.
 */
public final class LeanClient {
    public static final Logger LOG = LogManager.getLogger("Lean");
    private static final LeanClient INSTANCE = new LeanClient();

    private Minecraft mc;
    private Profile profile;
    private ToggleSprint toggleSprint;
    private CpsCounter cps;
    private InventoryCounts counts;
    private Fps fps;
    private Fullbright fullbright;
    private Zoom zoom;
    private Waypoints waypoints;
    private final Combat combat = new Combat();
    private InfoElements.Stopwatch stopwatch;
    private WorldDraw worldDraw;
    private List<HudElement> hud = Collections.emptyList();
    private List<Mod> mods = Collections.emptyList();
    private AutoTest autoTest;
    private boolean ready;
    /**
     * A screen a key asked for, opened at the start of the next tick. Opening it right away would
     * hand the same key press to the new screen (the game passes each key to the open screen right
     * after the key bindings), and the HUD editor closes on its own key: it would shut at once.
     */
    private GuiScreen pendingScreen;
    /** Game ticks since start (rainbow colors step with it). */
    public int ticks;
    /** HUD frames drawn so far, and nanoseconds spent in Lean's drawing (the autotest reads them). */
    public long frames;
    public long drawNanos;

    private LeanClient() {
    }

    public static LeanClient get() {
        return INSTANCE;
    }

    /** Called once, after the game window and resources are ready. */
    public void init(Minecraft mc) {
        this.mc = mc;
        File dir = new File(mc.mcDataDir, "lean");
        profile = Profile.load(new File(dir, "profile.json"));
        toggleSprint = new ToggleSprint(this);
        cps = new CpsCounter(this);
        counts = new InventoryCounts(this);
        fps = new Fps(this);
        fullbright = new Fullbright(this);
        zoom = new Zoom(this);
        waypoints = new Waypoints(new File(dir, "waypoints.json"));
        stopwatch = new InfoElements.Stopwatch(this);
        worldDraw = new WorldDraw(this);
        hud = Arrays.<HudElement>asList(toggleSprint, cps, new Coords(this), new PotCounter(this, counts), new ItemCounter(this, counts),
            new ArmorStatus(this), new PotionEffects(this), new Keystrokes(this), fps, new Ping(this),
            new InfoElements.Cooldowns(this), new Compass(this), new InfoElements.Saturation(this),
            new InfoElements.ComboCounter(this, combat), new InfoElements.ReachDisplay(this, combat),
            new InfoElements.Clock(this), new InfoElements.Memory(this), new InfoElements.ServerAddress(this),
            new InfoElements.Playtime(this), stopwatch, new InfoElements.PackDisplay(this),
            new Sidebar(this), new Minimap(this));
        mods = Mods.build(hud);
        // Dev only: -Dlean.dev.autotest=true, or LEAN_DEV_AUTOTEST=1 when started by the launcher.
        if (Boolean.getBoolean("lean.dev.autotest") || "1".equals(System.getenv("LEAN_DEV_AUTOTEST"))) {
            autoTest = new AutoTest(this);
        }
        // Resource reloads give textures new ids; recorded HUD drawings must be redone.
        if (mc.getResourceManager() instanceof IReloadableResourceManager) {
            ((IReloadableResourceManager) mc.getResourceManager()).registerReloadListener(new IResourceManagerReloadListener() {
                @Override
                public void onResourceManagerReload(IResourceManager manager) {
                    GlCache.invalidateAll();
                }
            });
        }
        ready = true;
        LOG.info("Lean client ready, profile '{}' ({})", profile.name(), profile.id());
    }

    /** Start of every game tick (20 per second). */
    public void onTick() {
        if (!ready) {
            return;
        }
        ticks++;
        Tweaks.refresh(profile);
        if (pendingScreen != null) {
            if (mc.currentScreen == null) {
                mc.displayGuiScreen(pendingScreen);
            }
            pendingScreen = null;
        }
        toggleSprint.holdKey();
        counts.tick();
        fullbright.tick();
        zoom.tick();
        combat.tick(mc, ticks);
        Freelook.tick(this);
        Blur.menuTick(mc);
        if (!Tweaks.motionBlur) {
            Blur.resetMotion();
        }
        worldDraw.tick();
        Badges.tick(mc, ticks);
        LunarBadges.tick(mc, ticks);
        // Only elements that are on do any work.
        for (int i = 0; i < hud.size(); i++) {
            HudElement element = hud.get(i);
            if (element.visible()) {
                element.tick();
            }
        }
        if (autoTest != null) {
            autoTest.tick();
        }
    }

    /**
     * A key or mouse button was pressed. Mouse buttons arrive as {@code button - 100}, so left
     * click is -100 and right click is -99, the same way the game's key bindings see them.
     */
    public void onKeyPress(int keyCode) {
        if (!ready || mc.currentScreen != null || keyCode == 0) {
            return;
        }
        if (keyCode == -100) {
            cps.click(true);
        } else if (keyCode == -99) {
            cps.click(false);
        }
        if (keyCode == mc.gameSettings.keyBindSprint.getKeyCode()) {
            toggleSprint.onSprintKey();
        }
        Freelook.onKey(this, keyCode);
        if (profile.enabled("stopwatch") && keyCode == profile.key("stopwatch")) {
            stopwatch.press();
        }
        if (keyCode == profile.key("hudEditor")) {
            pendingScreen = new HudEditorScreen(this);
        } else if (profile.enabled("waypoints")) {
            if (keyCode == profile.key("addWaypoint")) {
                waypoints.addHere(mc);
            } else if (keyCode == profile.key("waypointMenu")) {
                pendingScreen = new WaypointScreen(this);
            }
        }
    }

    /** End of the in-game HUD pass. */
    public void onRenderHud() {
        frames++;
        // F3 shows the debug screen: Lean's HUD steps aside so it can be read.
        if (!ready || mc.gameSettings.showDebugInfo || mc.currentScreen instanceof HudEditorScreen || mc.currentScreen instanceof ModMenuScreen
            || mc.currentScreen instanceof ModSettingsScreen) {
            return;
        }
        long start = System.nanoTime();
        if (fps.visible()) {
            fps.frame();
        }
        HudRenderer.draw(mc, profile, hud, false, ticks);
        drawNanos += System.nanoTime() - start;
    }

    /** The world's field of view for this frame (zoom). */
    public float zoomFov(float fov) {
        return ready ? zoom.fov(fov) : fov;
    }

    /** The brightness to write to options.txt (fullbright never gets saved). */
    public float savedGamma(float current) {
        return ready ? fullbright.savedGamma(current) : current;
    }

    public Zoom zoom() {
        return zoom;
    }

    /** The mouse wheel turned in game; true when a feature used it (zoom). */
    public boolean onScroll(int wheel) {
        return ready && zoom.scrolled(wheel);
    }

    public List<Mod> mods() {
        return mods;
    }

    /** You attacked an entity (Combo Counter, Reach Display). */
    public void onAttack(net.minecraft.entity.Entity target) {
        if (ready) {
            combat.onAttack(mc, target, ticks);
        }
    }

    /** World pass, right before the hand is drawn. */
    public void onRenderWorld(float partialTicks) {
        if (ready) {
            long start = System.nanoTime();
            worldDraw.render(partialTicks);
            drawNanos += System.nanoTime() - start;
        }
        if (ready && profile.enabled("waypoints")) {
            long start = System.nanoTime();
            waypoints.render(mc, partialTicks, profile.flag("waypoints", "showDistance"));
            drawNanos += System.nanoTime() - start;
        }
    }

    public Minecraft mc() {
        return mc;
    }

    public Profile profile() {
        return profile;
    }

    public List<HudElement> hud() {
        return hud;
    }

    public Waypoints waypoints() {
        return waypoints;
    }

    public CpsCounter cps() {
        return cps;
    }

    public ToggleSprint toggleSprint() {
        return toggleSprint;
    }
}
