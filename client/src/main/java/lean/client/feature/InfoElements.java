package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import lean.client.hud.TextElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import java.util.Calendar;
import java.util.List;

/** The small text HUD mods. Each updates its line once a tick, only while it is on. */
public final class InfoElements {
    private InfoElements() {}

    /** Ender pearl and golden apple cooldowns, started when one leaves your inventory. */
    public static final class Cooldowns extends TextElement {
        private int pearls = -1;
        private int gapples = -1;
        private int gods = -1;
        private int pearlEnd;
        private int pearlStart;
        private int gappleEnd;
        private int godEnd;

        public Cooldowns(LeanClient client) {
            super(client, "cooldowns");
        }

        @Override
        protected void collect(Lines out) {
            int t = client.ticks;
            int p = 0;
            int g = 0;
            int e = 0;
            for (ItemStack s : client.mc().thePlayer.inventory.mainInventory) {
                if (s == null) {
                    continue;
                }
                if (s.getItem() == Items.ender_pearl) {
                    p += s.stackSize;
                } else if (s.getItem() == Items.golden_apple) {
                    if (s.getMetadata() == 0) {
                        g += s.stackSize;
                    } else {
                        e += s.stackSize;
                    }
                }
            }
            Profile pr = client.profile();
            if (pearls >= 0 && p < pearls) {
                pearlStart = t;
                pearlEnd = t + Math.round(pr.number(id(), "pearl", 16f) * 20);
            } else if (pearls >= 0 && p > pearls && t - pearlStart < 20) {
                pearlEnd = t; // the server gave the pearl back: it was not thrown
            }
            if (gapples >= 0 && g < gapples) {
                gappleEnd = t + Math.round(pr.number(id(), "gapple", 0f) * 20);
            }
            if (gods >= 0 && e < gods) {
                godEnd = t + Math.round(pr.number(id(), "godApple", 0f) * 60 * 20);
            }
            pearls = p;
            gapples = g;
            gods = e;
            line(out, "Pearl", pearlEnd - t, 0xFFC080FF);
            line(out, "Gapple", gappleEnd - t, 0xFFFFD040);
            line(out, "God Apple", godEnd - t, 0xFFFF55FF);
        }

        private void line(Lines out, String name, int ticks, int color) {
            if (ticks > 0) {
                out.add(label(name, format(ticks)), color);
            }
        }

        private static String format(int ticks) {
            if (ticks >= 20 * 60) {
                int s = ticks / 20;
                return s / 60 + "m " + s % 60 + "s";
            }
            return String.format("%.1fs", ticks / 20f);
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Pearl", "12.4s"), 0xFFC080FF);
            out.add(label("Gapple", "3.0s"), 0xFFFFD040);
        }
    }

    /** Hunger saturation: how long until hunger starts going down. */
    public static final class Saturation extends TextElement {
        public Saturation(LeanClient client) {
            super(client, "saturation");
        }

        @Override
        protected void collect(Lines out) {
            out.add(label("Saturation", String.format("%.1f", client.mc().thePlayer.getFoodStats().getSaturationLevel())));
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Saturation", "7.2"));
        }
    }

    public static final class ComboCounter extends TextElement {
        private final Combat combat;

        public ComboCounter(LeanClient client, Combat combat) {
            super(client, "combo");
            this.combat = combat;
        }

        @Override
        protected void collect(Lines out) {
            if (combat.combo > 0 || !client.profile().flag(id(), "hideZero", false)) {
                out.add(label("Combo", Integer.toString(combat.combo)));
            }
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Combo", "4"));
        }
    }

    public static final class ReachDisplay extends TextElement {
        private final Combat combat;

        public ReachDisplay(LeanClient client, Combat combat) {
            super(client, "reach");
            this.combat = combat;
        }

        @Override
        protected void collect(Lines out) {
            if (combat.reach < 0 || client.ticks - combat.reachTick > 20 * 3) {
                if (!client.profile().flag(id(), "hideIdle", false)) {
                    out.add(label("Reach", "-"));
                }
                return;
            }
            out.add(label("Reach", String.format("%.2f", combat.reach)));
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Reach", "2.87"));
        }
    }

    public static final class Clock extends TextElement {
        public Clock(LeanClient client) {
            super(client, "clock");
        }

        @Override
        protected void collect(Lines out) {
            out.add(time(Calendar.getInstance()));
        }

        private String time(Calendar c) {
            Profile p = client.profile();
            int h = c.get(Calendar.HOUR_OF_DAY);
            int m = c.get(Calendar.MINUTE);
            boolean twelve = !"24h".equals(p.text(id(), "format", "12h"));
            StringBuilder b = new StringBuilder(12);
            b.append(twelve ? (h % 12 == 0 ? 12 : h % 12) : h).append(':');
            if (m < 10) {
                b.append('0');
            }
            b.append(m);
            if (p.flag(id(), "seconds", false)) {
                int s = c.get(Calendar.SECOND);
                b.append(':');
                if (s < 10) {
                    b.append('0');
                }
                b.append(s);
            }
            if (twelve) {
                b.append(h < 12 ? " AM" : " PM");
            }
            return b.toString();
        }

        @Override
        protected void sample(Lines out) {
            out.add("4:20 PM");
        }
    }

    /** Memory the game uses, refreshed once a second. */
    public static final class Memory extends TextElement {
        private int ticks;
        private String line = "";

        public Memory(LeanClient client) {
            super(client, "memory");
        }

        @Override
        protected void collect(Lines out) {
            if (ticks++ % 20 == 0) {
                Runtime r = Runtime.getRuntime();
                long used = (r.totalMemory() - r.freeMemory()) >> 20;
                long max = r.maxMemory() >> 20;
                line = label("Memory", (used * 100 / Math.max(1, max)) + "% " + used + "/" + max + "MB");
            }
            out.add(line);
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Memory", "38% 780/2048MB"));
        }
    }

    public static final class ServerAddress extends TextElement {
        public ServerAddress(LeanClient client) {
            super(client, "serverAddress");
        }

        @Override
        protected void collect(Lines out) {
            Minecraft mc = client.mc();
            ServerData d = mc.getCurrentServerData();
            out.add(mc.isSingleplayer() || d == null ? "Singleplayer" : d.serverIP);
        }

        @Override
        protected void sample(Lines out) {
            out.add("play.example.net");
        }
    }

    /** Time since you joined this world or server. */
    public static final class Playtime extends TextElement {
        private Object world;
        private int since;

        public Playtime(LeanClient client) {
            super(client, "playtime");
        }

        @Override
        protected void collect(Lines out) {
            if (world != client.mc().theWorld) {
                world = client.mc().theWorld;
                since = client.ticks;
            }
            int s = (client.ticks - since) / 20;
            String v = s >= 3600 ? s / 3600 + "h " + s / 60 % 60 + "m" : s / 60 + "m " + s % 60 + "s";
            out.add(label("Playtime", v));
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Playtime", "1h 12m"));
        }
    }

    /** Its key starts, stops and then resets it. */
    public static final class Stopwatch extends TextElement {
        private long start;
        private long stopped = -1;
        private boolean running;

        public Stopwatch(LeanClient client) {
            super(client, "stopwatch");
        }

        public void press() {
            long now = System.currentTimeMillis();
            if (running) {
                running = false;
                stopped = now - start;
            } else if (stopped >= 0) {
                stopped = -1;
            } else {
                running = true;
                start = now;
            }
        }

        @Override
        protected void collect(Lines out) {
            long ms = running ? System.currentTimeMillis() - start : Math.max(0, stopped);
            long tenths = ms / 100;
            out.add(label("Stopwatch", tenths / 600 + ":" + (tenths / 10 % 60 < 10 ? "0" : "") + tenths / 10 % 60 + "." + tenths % 10),
                running ? 0 : stopped >= 0 ? 0xFFFFFF55 : 0);
        }

        @Override
        protected void sample(Lines out) {
            out.add(label("Stopwatch", "1:23.4"));
        }
    }

    /** The resource pack on top (or all of them), checked once a second. */
    public static final class PackDisplay extends TextElement {
        private int ticks;
        private final java.util.ArrayList<String> names = new java.util.ArrayList<String>();

        public PackDisplay(LeanClient client) {
            super(client, "packDisplay");
        }

        @Override
        protected void collect(Lines out) {
            if (ticks++ % 20 == 0) {
                names.clear();
                List<?> entries = client.mc().getResourcePackRepository().getRepositoryEntries();
                boolean all = client.profile().flag(id(), "showAll", false);
                for (int i = entries.size() - 1; i >= 0; i--) {
                    String n = ((net.minecraft.client.resources.ResourcePackRepository$Entry) entries.get(i)).getResourcePackName();
                    names.add(n.endsWith(".zip") ? n.substring(0, n.length() - 4) : n);
                    if (!all) {
                        break;
                    }
                }
                if (names.isEmpty()) {
                    names.add("Default");
                }
            }
            for (int i = 0; i < names.size(); i++) {
                out.add(names.get(i));
            }
        }

        @Override
        protected void sample(Lines out) {
            out.add("Pot Pack 16x");
        }
    }
}
