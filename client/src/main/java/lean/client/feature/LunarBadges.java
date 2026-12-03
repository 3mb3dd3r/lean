package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lunar Badge: a small moon by players who have used Lunar Client, on name tags and in the tab
 * list. Off by default. Badges draws it (the Lean icon wins when a player has both).
 *
 * <p>The answer comes from Lunar's public HTTP API: {@code GET /v1/user/{uuid}/appearance} is 200
 * for an account that has used Lunar Client and 404 for one that has not. Only the status code is
 * read. It does not say whether the player is on Lunar right now.
 *
 * <p>The game thread notes the UUIDs of players loaded around you once a second (the 1.7.10 tab
 * list has names only, so a tab row gets the moon once that player has been near you). A background
 * thread asks about each new UUID, at most one request a second, and the answer is kept 30 minutes.
 */
public final class LunarBadges {
    private LunarBadges() {}

    private static final String API = System.getProperty("lean.lunar.url", "https://api.lunarclientprod.com/v1/user/");
    private static final long KEEP_MS = 30 * 60 * 1000L;
    private static final long GAP_MS = 1000;
    private static final int MAX_ANSWERS = 5000;
    private static final int MAX_QUEUE = 500;

    // Settings, copied from the profile by Tweaks.refresh.
    public static boolean on;
    public static boolean tabList;

    /** UUID -> when it was answered (ms): positive if the account has used Lunar, negative if not. */
    private static final Map<UUID, Long> answers = new ConcurrentHashMap<UUID, Long>();
    /** Names (as the game spells them) of the players around you with a Lunar account; replaced whole. */
    private static volatile Set<String> names = Collections.emptySet();

    public static boolean has(String name) {
        return on && names.contains(name);
    }

    // ---- the game thread ----------------------------------------------------------------------

    /** Name -> UUID of the players seen on this server; game thread only. */
    private static final Map<String, UUID> uuids = new HashMap<String, UUID>();
    private static final Set<String> build = new HashSet<String>();

    /** Every game tick. */
    public static void tick(Minecraft mc, int ticks) {
        boolean onServer = on && mc.theWorld != null && mc.getNetHandler() != null
            && (Badges.devTest || !mc.isSingleplayer());
        if (!onServer) {
            if (!uuids.isEmpty() || !names.isEmpty()) {
                uuids.clear();
                names = Collections.emptySet();
            }
            setActive(false);
            return;
        }
        if (ticks % 20 != 0) {
            return;
        }
        setActive(true);
        if (uuids.size() > 2000) {
            uuids.clear();
        }
        long now = System.currentTimeMillis();
        List<?> players = mc.theWorld.playerEntities;
        for (int i = 0; i < players.size(); i++) {
            EntityPlayer p = (EntityPlayer) players.get(i);
            if (p == mc.thePlayer || p.getGameProfile() == null) {
                continue; // you are on Lean
            }
            UUID id = p.getGameProfile().getId();
            if (id == null || id.version() != 4) {
                continue; // offline-mode and NPC UUIDs are never Lunar accounts
            }
            uuids.put(p.getCommandSenderName(), id);
            Long answered = answers.get(id);
            if (answered == null || now - Math.abs(answered) > KEEP_MS) {
                ask(id);
            }
        }
        build.clear();
        for (Map.Entry<String, UUID> e : uuids.entrySet()) {
            Long answered = answers.get(e.getValue());
            if (answered != null && answered > 0) {
                build.add(e.getKey());
            }
        }
        if (!build.equals(names)) {
            names = new HashSet<String>(build);
        }
    }

    // ---- lookups, on their own thread ---------------------------------------------------------

    private static final Object LOCK = new Object();
    private static final Set<UUID> queue = new LinkedHashSet<UUID>(); // guarded by LOCK
    private static boolean active;                                     // guarded by LOCK
    private static Thread thread;

    private static void ask(UUID id) {
        synchronized (LOCK) {
            if (queue.size() < MAX_QUEUE && queue.add(id)) {
                LOCK.notifyAll();
            }
        }
    }

    private static void setActive(boolean value) {
        synchronized (LOCK) {
            if (active == value) {
                return;
            }
            active = value;
            if (!value) {
                queue.clear();
            } else if (thread == null) {
                thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        loop();
                    }
                }, "Lean Lunar badges");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                thread.start();
            }
            LOCK.notifyAll();
        }
    }

    private static void loop() {
        long backoff = 0;
        String lastError = null;
        while (true) {
            UUID id;
            try {
                synchronized (LOCK) {
                    while (!active || queue.isEmpty()) {
                        LOCK.wait();
                    }
                    Iterator<UUID> it = queue.iterator();
                    id = it.next();
                    it.remove();
                }
            } catch (InterruptedException e) {
                return;
            }
            long pause = GAP_MS;
            try {
                int code = status(id);
                if (code == 200 || code == 404) {
                    if (answers.size() >= MAX_ANSWERS) {
                        answers.clear();
                    }
                    long now = System.currentTimeMillis();
                    answers.put(id, code == 200 ? now : -now);
                    backoff = 0;
                    lastError = null;
                } else {
                    throw new IllegalStateException("Lunar's API answered " + code);
                }
            } catch (Exception e) {
                ask(id); // try this one again after the pause
                backoff = backoff == 0 ? 60 : Math.min(backoff * 2, 600);
                pause = backoff * 1000L;
                String message = e.getClass().getSimpleName() + ": " + e.getMessage();
                if (!message.equals(lastError)) { // say it once, not every retry
                    LeanClient.LOG.warn("Lean Lunar badges: {} (retrying in {} s)", message, backoff);
                    lastError = message;
                }
            }
            try {
                Thread.sleep(pause);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** The status code of Lunar's appearance lookup for {@code id}; the body is not read. */
    private static int status(UUID id) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API + id + "/appearance").openConnection();
        try {
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestProperty("User-Agent", "Lean");
            return c.getResponseCode();
        } finally {
            c.disconnect();
        }
    }

    public static void refresh(Profile p) {
        on = p.enabled("lunarBadge");
        tabList = p.flag("lunarBadge", "tabList", true);
    }
}
