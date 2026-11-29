package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.TextElement;

/** Golden apples, ender pearls and debuff splash potions (Slowness, Poison) in your inventory. */
public final class ItemCounter extends TextElement {
    private static final String ID = "itemCounter";
    private final InventoryCounts counts;

    public ItemCounter(LeanClient client, InventoryCounts counts) {
        super(client, ID);
        this.counts = counts;
    }

    @Override
    protected void collect(Lines out) {
        lines(out, counts.gapples, counts.pearls, counts.debuffs);
    }

    private void lines(Lines out, int gapples, int pearls, int debuffs) {
        boolean hideZero = client.profile().flag(ID, "hideZero", false);
        if (client.profile().flag(ID, "gapples") && !(hideZero && gapples == 0)) {
            out.add(label("Gapples", Integer.toString(gapples)));
        }
        if (client.profile().flag(ID, "pearls") && !(hideZero && pearls == 0)) {
            out.add(label("Pearls", Integer.toString(pearls)));
        }
        if (client.profile().flag(ID, "debuffs") && !(hideZero && debuffs == 0)) {
            out.add(label("Debuffs", Integer.toString(debuffs)));
        }
    }

    @Override
    protected void sample(Lines out) {
        lines(out, 8, 16, 4);
    }
}
