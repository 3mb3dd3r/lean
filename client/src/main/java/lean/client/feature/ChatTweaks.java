package lean.client.feature;

import lean.client.LeanClient;
import lean.client.Profile;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import java.util.Calendar;

/**
 * Chat: a longer history, timestamps, repeated messages stacked into one line with a count,
 * a word filter and the background's opacity. Work happens per message, not per frame (the
 * background reads one cached number).
 */
public final class ChatTweaks {
    private ChatTweaks() {}

    private static final int FIRST_ID = 0x4C450000;
    private static int nextId = FIRST_ID;
    private static String lastText;
    private static int lastCount;
    private static int lastId;
    private static int seen = -1;
    private static boolean on;
    private static int history = 100;
    private static float background = 1f;
    private static String[] filters = new String[0];
    private static boolean timestamps;
    private static boolean compact;
    private static boolean twelveHour;

    private static void refresh() {
        Profile p = LeanClient.get().profile();
        if (p == null || p.version() == seen) {
            return;
        }
        seen = p.version();
        on = p.enabled("chat");
        history = Math.round(p.number("chat", "history", 500f));
        background = p.number("chat", "background", 100f) / 100f;
        timestamps = p.flag("chat", "timestamps", true);
        compact = p.flag("chat", "compact", true);
        twelveHour = "12h".equals(p.text("chat", "timeFormat", "24h"));
        String raw = p.text("chat", "filter", "");
        String[] parts = raw.split(",");
        int n = 0;
        for (String s : parts) {
            if (!s.trim().isEmpty()) {
                n++;
            }
        }
        filters = new String[n];
        n = 0;
        for (String s : parts) {
            if (!s.trim().isEmpty()) {
                filters[n++] = s.trim().toLowerCase();
            }
        }
    }

    /** A message arrived; true when Chat printed it (or dropped it) itself. */
    public static boolean print(GuiNewChat chat, IChatComponent message) {
        refresh();
        if (!on) {
            return false;
        }
        String plain = message.getUnformattedText();
        if (filters.length > 0) {
            String low = plain.toLowerCase();
            for (String f : filters) {
                if (low.contains(f)) {
                    return true;
                }
            }
        }
        IChatComponent out = message;
        int id;
        if (compact && plain.equals(lastText) && !plain.trim().isEmpty()) {
            lastCount++;
            out = message.createCopy();
            out.appendText(" §7(" + lastCount + ")");
            id = lastId;
        } else {
            lastText = plain;
            lastCount = 1;
            id = lastId = nextId++;
            if (nextId > FIRST_ID + 0xFFFF) {
                nextId = FIRST_ID;
            }
        }
        if (timestamps) {
            out = new ChatComponentText("§7[" + time() + "] §r").appendSibling(out);
        }
        chat.printChatMessageWithOptionalDeletion(out, id);
        return true;
    }

    private static String time() {
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY);
        int m = c.get(Calendar.MINUTE);
        if (twelveHour) {
            int h12 = h % 12 == 0 ? 12 : h % 12;
            return h12 + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? "am" : "pm");
        }
        return (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
    }

    /** How many lines the chat keeps (the game keeps 100). */
    public static int history(int vanilla) {
        refresh();
        return on ? history : vanilla;
    }

    /** The chat line background: black, with its opacity scaled. Other colors (the scroll bar) pass. */
    public static int background(int color) {
        refresh();
        if (!on || (color & 0xFFFFFF) != 0) {
            return color;
        }
        int a = Math.round((color >>> 24) * background);
        return a << 24;
    }
}
