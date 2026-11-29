package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.TextElement;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.network.NetHandlerPlayClient;

/** Your latency to the server, from the tab list; looked up once a second. */
public final class Ping extends TextElement {
    private static final String ID = "ping";
    private int ticks;
    private int ping = -1;

    public Ping(LeanClient client) {
        super(client, ID);
    }

    @Override
    protected void collect(Lines out) {
        if (ticks++ % 20 == 0) {
            ping = lookup();
        }
        if (ping >= 0) {
            line(out, ping);
        }
    }

    private void line(Lines out, int ms) {
        int color = 0;
        if (client.profile().flag(ID, "colorByPing", false)) {
            color = ms < 80 ? 0xFF55FF55 : ms < 150 ? 0xFFFFFF55 : 0xFFFF5555;
        }
        out.add(label("Ping", ms + " ms"), color);
    }

    private int lookup() {
        NetHandlerPlayClient net = client.mc().getNetHandler();
        if (net == null) {
            return -1;
        }
        String me = client.mc().thePlayer.getCommandSenderName();
        for (Object o : net.playerInfoList) {
            GuiPlayerInfo info = (GuiPlayerInfo) o;
            if (info.name.equals(me)) {
                return info.responseTime;
            }
        }
        return -1;
    }

    @Override
    protected void sample(Lines out) {
        line(out, 42);
    }
}
