package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.GlCache;
import lean.client.hud.HudElement;
import lean.client.hud.HudStyle;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Scoreboard: the server's sidebar as a HUD element you can move and scale, with the red numbers
 * hidden if you like. The lines are read once a tick and the drawing is recorded until they
 * change, so a frame costs less than the game's own sidebar (which sorts and draws every frame).
 */
public final class Sidebar implements HudElement, GlCache.Painter {
    private static final String ID = "scoreboard";
    private final LeanClient client;
    private final HudStyle style = new HudStyle(ID, false, "none", "left");
    private final GlCache cache = new GlCache();
    private final List<String> lines = new ArrayList<String>();
    private final List<String> scores = new ArrayList<String>();
    private String title = "";
    private boolean present;
    private int width;
    private boolean ascii = true;
    private int version;
    private int settingsSeen = -1;
    private boolean hideNumbers;
    private int background;
    // What paint() draws.
    private FontRenderer paintFont;
    private int paintColor;
    private boolean paintSample;

    public Sidebar(LeanClient client) {
        this.client = client;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean visible() {
        return client.profile().enabled(ID);
    }

    @Override
    public HudStyle style() {
        return style;
    }

    @Override
    public void tick() {
        style.refresh(client.profile());
        if (client.profile().version() != settingsSeen) {
            settingsSeen = client.profile().version();
            hideNumbers = client.profile().flag(ID, "hideNumbers", true);
            background = Math.round(client.profile().number(ID, "background", 31f) * 2.55f);
            version++;
        }
        ScoreObjective objective = null;
        if (client.mc().theWorld != null) {
            objective = client.mc().theWorld.getScoreboard().getObjectiveInDisplaySlot(1);
        }
        if (objective == null) {
            if (present) {
                present = false;
                version++;
            }
            return;
        }
        Scoreboard board = objective.getScoreboard();
        Collection<?> all = board.getSortedScores(objective);
        Object[] sorted = all.toArray();
        int from = Math.max(0, sorted.length - 15);
        boolean changed = !present || !title.equals(objective.getDisplayName()) || lines.size() != sorted.length - from;
        int n = 0;
        for (int i = sorted.length - 1; i >= from; i--, n++) {
            Score s = (Score) sorted[i];
            ScorePlayerTeam team = board.getPlayersTeam(s.getPlayerName());
            String name = ScorePlayerTeam.formatPlayerName(team, s.getPlayerName());
            String score = "§c" + s.getScorePoints();
            if (changed || !name.equals(lines.get(n)) || !score.equals(scores.get(n))) {
                if (!changed) {
                    changed = true;
                }
            }
        }
        if (!changed) {
            return;
        }
        present = true;
        title = objective.getDisplayName();
        lines.clear();
        scores.clear();
        for (int i = sorted.length - 1; i >= from; i--) {
            Score s = (Score) sorted[i];
            ScorePlayerTeam team = board.getPlayersTeam(s.getPlayerName());
            lines.add(ScorePlayerTeam.formatPlayerName(team, s.getPlayerName()));
            scores.add("§c" + s.getScorePoints());
        }
        measure(client.mc().fontRendererObj, false);
        version++;
    }

    private List<String> shownLines(boolean sample) {
        if (!sample) {
            return lines;
        }
        List<String> l = new ArrayList<String>();
        l.add("§eKills: §f3");
        l.add("§eClass: §fBard");
        l.add("§ePearl: §f9.4s");
        return l;
    }

    private void measure(FontRenderer font, boolean sample) {
        List<String> l = shownLines(sample);
        String t = sample ? "§6§lHCF" : title;
        int w = font.getStringWidth(t);
        ascii = true;
        for (int i = 0; i < l.size(); i++) {
            int lw = font.getStringWidth(l.get(i));
            if (!hideNumbers && !sample) {
                lw += font.getStringWidth(": " + scores.get(i));
            }
            w = Math.max(w, lw);
            String s = l.get(i);
            for (int c = 0; c < s.length() && ascii; c++) {
                ascii = s.charAt(c) < 128 || s.charAt(c) == '§';
            }
        }
        width = w + 4;
    }

    private boolean sample(boolean preview) {
        return preview && !present;
    }

    @Override
    public int width(FontRenderer font, boolean preview) {
        if (sample(preview)) {
            measure(font, true);
            return width;
        }
        return present ? width : 0;
    }

    @Override
    public int height(FontRenderer font, boolean preview) {
        int n = sample(preview) ? 3 : lines.size();
        return (n + 1) * font.FONT_HEIGHT + 1;
    }

    @Override
    public void draw(FontRenderer font, int x, int y, int color, boolean preview) {
        paintFont = font;
        paintColor = color;
        paintSample = sample(preview);
        long stamp = ((long) version << 32) | ((long) (color & 0xFFFFFF) << 3) | (style.shadow ? 2 : 0) | (paintSample ? 1 : 0);
        cache.draw(x, y, stamp, !ascii, this);
    }

    @Override
    public void paint() {
        FontRenderer font = paintFont;
        List<String> l = shownLines(paintSample);
        String t = paintSample ? "§6§lHCF" : title;
        int lh = font.FONT_HEIGHT;
        if (background > 0) {
            Gui.drawRect(0, 0, width, lh + 1, Math.min(255, background + 16) << 24);
            Gui.drawRect(0, lh + 1, width, (l.size() + 1) * lh + 1, background << 24);
        }
        boolean shadow = style.shadow;
        font.drawString(t, (width - font.getStringWidth(t)) / 2, 1, paintColor, shadow);
        for (int i = 0; i < l.size(); i++) {
            int ly = (i + 1) * lh + 1;
            font.drawString(l.get(i), 2, ly, paintColor, shadow);
            if (!hideNumbers && !paintSample) {
                String s = scores.get(i);
                font.drawString(s, width - 2 - font.getStringWidth(s), ly, paintColor, shadow);
            }
        }
    }
}
