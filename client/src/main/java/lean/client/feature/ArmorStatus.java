package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.Batch;
import lean.client.hud.GlCache;
import lean.client.hud.HudElement;
import lean.client.hud.HudStyle;
import lean.client.Profile;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * Your armor (helmet to boots) and the held item, as item icons with durability left, colored
 * green, yellow or red. Stackable held items show their count. Vertical or horizontal, the
 * numbers left or right of the icons, as a number, a percentage or left/max.
 */
public final class ArmorStatus implements HudElement, GlCache.Painter {
    private static final String ID = "armorStatus";
    private static final int ICON = 16;
    private static final int ROW = 17;
    private static final int GREEN = 0xFF55FF55;
    private static final int YELLOW = 0xFFFFFF55;
    private static final int RED = 0xFFFF5555;

    private final LeanClient client;
    private final HudStyle style = new HudStyle(ID, false, "none", "left");
    private final RenderItem render = new RenderItem();
    private final Rows live = new Rows();
    private Rows sample;
    /** The numbers are recorded and replayed; the icons are drawn live (enchant glint moves). */
    private final GlCache textCache = new GlCache();
    private Rows paintRows;
    private int paintColor;
    private FontRenderer paintFont;

    /** Up to five items with their text and where each goes. */
    private static final class Rows {
        final ItemStack[] stacks = new ItemStack[5];
        final int[] values = new int[5];
        final String[] texts = new String[5];
        final int[] colors = new int[5];
        final int[] iconX = new int[5];
        final int[] iconY = new int[5];
        final int[] textX = new int[5];
        final int[] textY = new int[5];
        int count;
        int width;
        int height;
        /** The options the texts and layout were made with. */
        int options = -1;
        /** Bumped whenever a text, color or the layout changes. */
        int version;
    }

    public ArmorStatus(LeanClient client) {
        this.client = client;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public HudStyle style() {
        return style;
    }

    @Override
    public boolean visible() {
        return client.profile().enabled(ID);
    }

    /** The options as bits, read once per tick. */
    private int options() {
        Profile p = client.profile();
        String format = p.text(ID, "format", "left");
        return (p.flag(ID, "showDurability") ? 1 : 0)
            | ("percent".equals(format) ? 2 : "both".equals(format) ? 4 : 0)
            | (p.flag(ID, "showHeldItem", true) ? 8 : 0)
            | (p.flag(ID, "durabilityColors", true) ? 16 : 0)
            | ("horizontal".equals(p.text(ID, "layout", "vertical")) ? 32 : 0)
            | ("left".equals(p.text(ID, "durabilityPosition", "right")) ? 64 : 0);
    }

    @Override
    public void tick() {
        style.refresh(client.profile());
        EntityClientPlayerMP player = client.mc().thePlayer;
        int before = live.count;
        live.count = 0;
        if (player == null) {
            live.width = 0;
            return;
        }
        int opts = options();
        for (int slot = 3; slot >= 0; slot--) {
            add(live, player.inventory.armorInventory[slot], opts);
        }
        if ((opts & 8) != 0) {
            add(live, player.getHeldItem(), opts);
        }
        if (live.count != before || live.options != opts) {
            live.version++;
        }
        layout(client.mc().fontRendererObj, live, opts);
    }

    private static void add(Rows rows, ItemStack stack, int opts) {
        if (stack == null) {
            return;
        }
        int i = rows.count++;
        int value;
        int max = 0;
        int color;
        if (stack.isItemStackDamageable()) {
            max = stack.getMaxDurability();
            int left = max - stack.getMetadata();
            value = (opts & 1) != 0 ? left : -1;
            float frac = left / (float) max;
            color = (opts & 16) == 0 ? 0 : frac > 0.5f ? GREEN : frac > 0.25f ? YELLOW : RED;
        } else {
            value = stack.stackSize > 1 ? stack.stackSize : -1;
            color = 0;
            max = -1;
        }
        if (rows.texts[i] == null || rows.values[i] != value || rows.colors[i] != color || rows.options != opts) {
            if (value < 0) {
                rows.texts[i] = "";
            } else if (max > 0 && (opts & 2) != 0) {
                rows.texts[i] = Math.round(value * 100f / max) + "%";
            } else if (max > 0 && (opts & 4) != 0) {
                rows.texts[i] = value + "/" + max;
            } else {
                rows.texts[i] = Integer.toString(value);
            }
            rows.version++;
        }
        rows.stacks[i] = stack;
        rows.values[i] = value;
        rows.colors[i] = color;
    }

    /** Where icons and texts go; runs per tick, after the rows are filled. */
    private static void layout(FontRenderer font, Rows rows, int opts) {
        rows.options = opts;
        if (rows.count == 0) {
            rows.width = 0;
            rows.height = 0;
            return;
        }
        boolean horizontal = (opts & 32) != 0;
        boolean textLeft = (opts & 64) != 0;
        int widest = 0;
        for (int i = 0; i < rows.count; i++) {
            widest = Math.max(widest, font.getStringWidth(rows.texts[i]));
        }
        int x = 0;
        for (int i = 0; i < rows.count; i++) {
            int tw = font.getStringWidth(rows.texts[i]);
            if (horizontal) {
                int cell = tw > 0 ? ICON + 2 + tw : ICON;
                rows.iconY[i] = 0;
                rows.textY[i] = 4;
                if (textLeft) {
                    rows.textX[i] = x;
                    rows.iconX[i] = x + (tw > 0 ? tw + 2 : 0);
                } else {
                    rows.iconX[i] = x;
                    rows.textX[i] = x + ICON + 2;
                }
                x += cell + 4;
            } else {
                rows.iconY[i] = i * ROW;
                rows.textY[i] = i * ROW + 4;
                if (textLeft) {
                    rows.textX[i] = widest - tw;
                    rows.iconX[i] = widest > 0 ? widest + 2 : 0;
                } else {
                    rows.iconX[i] = 0;
                    rows.textX[i] = ICON + 2;
                }
            }
        }
        rows.width = horizontal ? x - 4 : widest > 0 ? ICON + 2 + widest : ICON;
        rows.height = horizontal ? ICON : rows.count * ROW - 1;
    }

    private Rows shown(FontRenderer font, boolean preview) {
        if (!preview || live.count > 0) {
            return live;
        }
        int opts = options();
        if (sample == null || sample.options != opts) {
            sample = new Rows();
            ItemStack[] gear = {
                new ItemStack(Items.diamond_helmet), new ItemStack(Items.diamond_chestplate),
                new ItemStack(Items.diamond_leggings), new ItemStack(Items.diamond_boots), new ItemStack(Items.diamond_sword)};
            gear[3].setMetadata(380);
            for (int i = 0; i < gear.length; i++) {
                if (i < 4 || (opts & 8) != 0) {
                    add(sample, gear[i], opts);
                }
            }
            layout(font, sample, opts);
            sample.version = live.version + 1000;
        }
        return sample;
    }

    @Override
    public int width(FontRenderer font, boolean preview) {
        return shown(font, preview).width;
    }

    @Override
    public int height(FontRenderer font, boolean preview) {
        return shown(font, preview).height;
    }

    @Override
    public void draw(FontRenderer font, int x, int y, int color, boolean preview) {
        Rows rows = shown(font, preview);
        RenderHelper.enableGUIStandardItemLighting();
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        for (int i = 0; i < rows.count; i++) {
            render.renderItemAndEffectIntoGUI(font, client.mc().getTextureManager(), rows.stacks[i], x + rows.iconX[i], y + rows.iconY[i]);
        }
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        RenderHelper.disableStandardItemLighting();
        paintRows = rows;
        paintFont = font;
        paintColor = color;
        long stamp = ((long) rows.version << 32) | ((long) (color & 0xFFFFFF) << 3) | (Batch.fontReady(font) ? 4 : 0) | (style.shadow ? 2 : 0) | (rows == live ? 0 : 1);
        textCache.draw(x, y, stamp, false, this);
        GL11.glColor4f(1f, 1f, 1f, 1f);
    }

    @Override
    public void paint() {
        Rows rows = paintRows;
        boolean batch = Batch.fontReady(paintFont);
        if (batch) {
            Batch.beginText(client.mc());
        }
        for (int i = 0; i < rows.count; i++) {
            if (!rows.texts[i].isEmpty()) {
                int c = rows.colors[i] == 0 ? paintColor : rows.colors[i];
                if (batch) {
                    Batch.text(paintFont, rows.texts[i], rows.textX[i], rows.textY[i], c, style.shadow);
                } else {
                    paintFont.drawString(rows.texts[i], rows.textX[i], rows.textY[i], c, style.shadow);
                }
            }
        }
        if (batch) {
            Batch.endText();
        }
    }
}
