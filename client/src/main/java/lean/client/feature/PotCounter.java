package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.TextElement;

/** Number of splash Instant Health potions in your inventory. */
public final class PotCounter extends TextElement {
    private static final String ID = "potCounter";
    private final InventoryCounts counts;

    public PotCounter(LeanClient client, InventoryCounts counts) {
        super(client, ID);
        this.counts = counts;
    }

    private void line(Lines out, int pots) {
        int warn = Math.round(client.profile().number(ID, "lowWarning", 0f));
        int color = warn > 0 && pots <= warn ? client.profile().color(ID, "lowColor", 0xFFFF5555) : 0;
        out.add(label("Pots", Integer.toString(pots)), color);
    }

    @Override
    protected void collect(Lines out) {
        line(out, counts.healthPots);
    }

    @Override
    protected void sample(Lines out) {
        line(out, 32);
    }
}
