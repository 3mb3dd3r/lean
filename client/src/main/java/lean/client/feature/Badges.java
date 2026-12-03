package lean.client.feature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lean.client.LeanClient;
import lean.client.Profile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lean Badge: the Lean icon next to the names of other players who are on Lean, on nametags and
 * in the tab list. Also draws Lunar Badge's moon (LunarBadges finds who gets it).
 *
 * <p>A background thread talks to the badge service (badges/ in this repo, a Cloudflare Worker).
 * It proves who you are with Mojang's session "join" check, the one every server does at login,
 * so the game's access token only ever goes to Mojang. Then, every 30 seconds while you are on a
 * server, one small request says you are online and asks which of the players you can see are too.
 * The game thread only collects names once a second; drawing reads a set that the thread swaps.
 */
public final class Badges {
    private Badges() {}

    private static final String SERVICE = System.getProperty("lean.badges.url", "https://lean-badges.dombology.workers.dev");
    /** Ticks on a server before the first sign-in: keeps clear of the server's own login check. */
    private static final int SETTLE_TICKS = 100;
    private static final long MIN_GAP_MS = 3000;

    // Settings, copied from the profile by Tweaks.refresh.
    public static boolean on;
    public static boolean showMine;
    public static boolean tabList;

    /** Names (spelled as the game spells them) that are online with Lean; replaced whole, never changed. */
    private static volatile Set<String> online = Collections.emptySet();

    /** Autotest only: a singleplayer world counts as a server and Mojang's check is skipped (the local dev service trusts names). */
    public static boolean devTest;

    public static boolean has(String name) {
        return on && online.contains(name);
    }

    // ---- names, collected on the game thread ------------------------------------------------

    private static final Object LOCK = new Object();
    private static String[] wanted = new String[0]; // guarded by LOCK
    private static boolean wantedGrew;               // guarded by LOCK
    private static boolean active;                   // guarded by LOCK
    private static boolean hidden;                   // guarded by LOCK
    private static Thread thread;
    private static Minecraft mc;
    private static int onServerSince = -1;
    private static final Set<String> seen = new HashSet<String>();
    private static final Set<String> collect = new HashSet<String>();

    /** Every game tick. */
    public static void tick(Minecraft game, int ticks) {
        mc = game;
        NetHandlerPlayClient net = game.getNetHandler();
        boolean onServer = on && game.theWorld != null && net != null && (devTest || !game.isSingleplayer());
        if (!onServer) {
            onServerSince = -1;
            if (!seen.isEmpty() || online != Collections.<String>emptySet()) {
                seen.clear();
                online = Collections.emptySet();
            }
            setActive(false);
            return;
        }
        if (onServerSince < 0) {
            onServerSince = ticks;
        }
        if (ticks - onServerSince < SETTLE_TICKS || ticks % 20 != 0) {
            return;
        }
        collect.clear();
        collect.add(game.getSession().getUsername());
        List<?> tab = net.playerInfoList;
        for (int i = 0; i < tab.size(); i++) {
            collect.add(((GuiPlayerInfo) tab.get(i)).name);
        }
        List<?> players = game.theWorld.playerEntities;
        for (int i = 0; i < players.size(); i++) {
            collect.add(((EntityPlayer) players.get(i)).getCommandSenderName());
        }
        boolean grew = !seen.containsAll(collect);
        synchronized (LOCK) {
            if (grew || collect.size() != seen.size() || hidden == showMine) {
                wanted = collect.toArray(new String[collect.size()]);
                wantedGrew |= grew;
                hidden = !showMine;
                LOCK.notifyAll();
            }
        }
        if (grew || collect.size() != seen.size()) {
            seen.clear();
            seen.addAll(collect);
        }
        setActive(true);
    }

    private static void setActive(boolean value) {
        synchronized (LOCK) {
            if (active == value) {
                return;
            }
            active = value;
            if (value && thread == null) {
                thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        loop();
                    }
                }, "Lean badges");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                thread.start();
            }
            LOCK.notifyAll();
        }
    }

    // ---- the service, on its own thread -----------------------------------------------------

    private static String token;
    private static long tokenExpires;
    private static String lastError;

    private static void loop() {
        long nextSync = 0;
        long lastSync = 0;
        long backoff = 0;
        while (true) {
            String[] names;
            boolean hide;
            try {
                synchronized (LOCK) {
                    while (true) {
                        long now = System.currentTimeMillis();
                        if (!active) {
                            LOCK.wait();
                            continue;
                        }
                        long due = wantedGrew && backoff == 0 ? Math.max(lastSync + MIN_GAP_MS, now) : nextSync;
                        if (due <= now) {
                            break;
                        }
                        LOCK.wait(due - now);
                    }
                    names = wanted;
                    hide = hidden;
                    wantedGrew = false;
                }
            } catch (InterruptedException e) {
                return;
            }
            lastSync = System.currentTimeMillis();
            int waitSeconds;
            try {
                waitSeconds = sync(names, hide);
                backoff = 0;
                lastError = null;
            } catch (Exception e) {
                backoff = backoff == 0 ? 60 : Math.min(backoff * 2, 600);
                waitSeconds = (int) backoff;
                String message = e.getClass().getSimpleName() + ": " + e.getMessage();
                if (!message.equals(lastError)) { // say it once, not every retry
                    LeanClient.LOG.warn("Lean badges: {} (retrying in {} s)", message, backoff);
                    lastError = message;
                }
            }
            nextSync = System.currentTimeMillis() + waitSeconds * 1000L;
        }
    }

    /** One sync; signs in first when needed. Returns the seconds until the next one. */
    private static int sync(String[] names, boolean hide) throws Exception {
        if (token == null || System.currentTimeMillis() / 1000 > tokenExpires - 300) {
            signIn();
        }
        JsonObject body = new JsonObject();
        body.addProperty("token", token);
        body.addProperty("hidden", hide);
        JsonArray list = new JsonArray();
        for (String n : names) {
            list.add(new com.google.gson.JsonPrimitive(n));
        }
        body.add("names", list);
        JsonObject reply = post("/v1/sync", body);
        if (reply == null) { // token refused (e.g. the service changed its key): sign in again next time
            token = null;
            throw new IllegalStateException("sync refused");
        }
        Set<String> now = new HashSet<String>();
        for (JsonElement e : reply.getAsJsonArray("online")) {
            now.add(e.getAsString());
        }
        online = now;
        int next = reply.has("next") ? reply.get("next").getAsInt() : 30;
        return Math.max(10, Math.min(next, 300));
    }

    private static void signIn() throws Exception {
        byte[] random = new byte[20];
        new SecureRandom().nextBytes(random);
        StringBuilder serverId = new StringBuilder();
        for (byte b : random) {
            serverId.append(String.format("%02x", b & 255));
        }
        // Mojang's join check. Throws if the session is not a real Microsoft/Mojang login.
        if (!devTest) {
            mc.getSessionService().joinServer(mc.getSession().getProfile(), mc.getSession().getToken(), serverId.toString());
        }
        JsonObject body = new JsonObject();
        body.addProperty("name", mc.getSession().getUsername());
        body.addProperty("serverId", serverId.toString());
        JsonObject reply = post("/v1/auth", body);
        if (reply == null) {
            throw new IllegalStateException("sign-in refused");
        }
        token = reply.get("token").getAsString();
        tokenExpires = reply.get("expires").getAsLong();
        LeanClient.LOG.info("Lean badges: signed in");
    }

    /** POSTs JSON; the reply on 200, null on 401/403, an exception otherwise. */
    private static JsonObject post(String path, JsonObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(SERVICE + path).openConnection();
        try {
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("User-Agent", "Lean");
            OutputStream out = c.getOutputStream();
            out.write(body.toString().getBytes("UTF-8"));
            out.close();
            int code = c.getResponseCode();
            if (code == 401 || code == 403) {
                return null;
            }
            if (code != 200) {
                throw new IllegalStateException("badge service answered " + code);
            }
            InputStreamReader in = new InputStreamReader(c.getInputStream(), "UTF-8");
            try {
                return new JsonParser().parse(in).getAsJsonObject();
            } finally {
                in.close();
            }
        } finally {
            c.disconnect();
        }
    }

    // ---- drawing (game thread) --------------------------------------------------------------

    /** Which icon: none, the Lean badge, or Lunar Badge's moon. */
    private static final int NONE = 0, LEAN = 1, LUNAR = 2;
    private static final String[] ICONS = {null, "/assets/lean/badge.png", "/assets/lean/lunar.png"};
    private static final int[] textures = {0, -1, -1};

    /** The icon by {@code name}: the Lean badge wins over the moon (they are on Lean now). */
    private static int iconFor(String name, boolean tab) {
        if (on && online.contains(name)) {
            return !tab || tabList ? LEAN : NONE;
        }
        if (LunarBadges.has(name) && (!tab || LunarBadges.tabList)) {
            return LUNAR;
        }
        return NONE;
    }

    private static boolean bindIcon(int icon) {
        if (textures[icon] < 0) {
            textures[icon] = 0;
            try {
                InputStream in = Badges.class.getResourceAsStream(ICONS[icon]);
                DynamicTexture t = new DynamicTexture(ImageIO.read(in));
                in.close();
                textures[icon] = t.getGlTextureId();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[icon]);
                // The icon is drawn smaller than it is: smooth it rather than drop pixels.
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            } catch (Exception e) {
                LeanClient.LOG.warn("Lean badges: could not load " + ICONS[icon], e);
            }
        }
        if (textures[icon] == 0) {
            return false;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[icon]);
        return true;
    }

    private static void quad(float x, float y, float size) {
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(x, y + size, 0, 0, 1);
        t.addVertexWithUV(x + size, y + size, 0, 1, 1);
        t.addVertexWithUV(x + size, y, 0, 1, 0);
        t.addVertexWithUV(x, y, 0, 0, 0);
        t.draw();
    }

    // Nametags: the badge sits left of the name, on a strip that widens the name's background.

    /** Set while the game draws a player's name tag that gets a badge; half the name's width. */
    public static boolean label;
    public static int labelHalf;
    private static int labelKind;
    /** The entity whose name tag passSpecialRender is drawing. */
    public static Entity labelEntity;

    /** Decides whether the name tag about to be drawn for {@code entity} gets a badge. */
    public static void beginLabel(Entity entity, String text, FontRenderer font) {
        labelKind = entity instanceof EntityPlayer ? iconFor(((EntityPlayer) entity).getCommandSenderName(), false) : NONE;
        label = labelKind != NONE;
        if (label) {
            labelHalf = font.getStringWidth(text) / 2;
        }
    }

    /** Adds the badge's strip to the name tag background being drawn. */
    public static void labelBackground(Tessellator t) {
        int left = -labelHalf - 10;
        int right = -labelHalf - 1;
        t.addVertex(left, -1, 0);
        t.addVertex(left, 8, 0);
        t.addVertex(right, 8, 0);
        t.addVertex(right, -1, 0);
    }

    /** Draws the badge after the name text; {@code color} is the text's (its alpha is reused). */
    public static void labelIcon(int color) {
        if (!bindIcon(labelKind)) {
            return;
        }
        int a = color >>> 24;
        GL11.glColor4f(1f, 1f, 1f, a == 0 ? 1f : a / 255f);
        quad(-labelHalf - 9.5f, -0.5f, 8f);
    }

    // Tab list: the badge takes the first 9 pixels of the name's cell.

    /** The plain name of the tab list row being drawn (set just before its text is). */
    public static String tabName;

    /** Draws the badge at the start of a tab row; returns how far to move the text. */
    public static int tabIcon(int x, int y) {
        String name = tabName;
        tabName = null;
        int icon = name == null ? NONE : iconFor(name, true);
        if (icon == NONE || !bindIcon(icon)) {
            return 0;
        }
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        quad(x, y, 8f);
        GL11.glDisable(GL11.GL_BLEND);
        return 9;
    }

    public static void refresh(Profile p) {
        on = p.enabled("leanBadge");
        showMine = p.flag("leanBadge", "showMine", true);
        tabList = p.flag("leanBadge", "tabList", true);
    }
}
