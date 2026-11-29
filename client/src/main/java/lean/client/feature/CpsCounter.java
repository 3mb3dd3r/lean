package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.TextElement;

/** Clicks per second over the last second, left and optionally right. Counts in-game clicks only. */
public final class CpsCounter extends TextElement {
    private static final String ID = "cps";
    /** Click times, newest last; a ring is plenty since nobody clicks 64 times a second. */
    private final long[] left = new long[64];
    private final long[] right = new long[64];
    private int leftNext;
    private int rightNext;

    public CpsCounter(LeanClient client) {
        super(client, ID);
    }

    public void click(boolean leftButton) {
        if (leftButton) {
            left[leftNext++ & 63] = System.currentTimeMillis();
        } else {
            right[rightNext++ & 63] = System.currentTimeMillis();
        }
    }

    private static int recent(long[] clicks, long now) {
        int n = 0;
        for (long t : clicks) {
            if (t != 0 && now - t < 1000L) {
                n++;
            }
        }
        return n;
    }

    /** Left clicks in the last second (keystrokes shows it on the mouse buttons). */
    public int leftCps() {
        return recent(left, System.currentTimeMillis());
    }

    public int rightCps() {
        return recent(right, System.currentTimeMillis());
    }

    private String line(int l, int r) {
        String value = client.profile().flag(ID, "showRight") ? l + " " + client.profile().text(ID, "separator", "|") + " " + r : Integer.toString(l);
        return label("CPS", value, "after");
    }

    @Override
    protected void collect(Lines out) {
        long now = System.currentTimeMillis();
        out.add(line(recent(left, now), recent(right, now)));
    }

    @Override
    protected void sample(Lines out) {
        out.add(line(0, 0));
    }
}
