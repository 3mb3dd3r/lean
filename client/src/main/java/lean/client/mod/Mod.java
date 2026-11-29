package lean.client.mod;

import lean.client.hud.HudElement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A mod as the menu shows it: name, its own options and, for HUD mods, the shared look options. */
public final class Mod {
    public final String id;
    public final String name;
    public final String description;
    /** Its own options, then (for HUD mods) the shared look options. */
    public final List<Option> options;
    /** How many of {@link #options} are its own; the rest are under "Look". */
    public final int ownCount;
    /** The HUD element, or null for mods that draw nothing on the HUD. */
    public final HudElement element;
    /** Menu tab: one of {@link #CATEGORIES}. */
    public final String category;

    /** Menu tabs, in order. "Sketchy" mods are listed only under their own tab. */
    public static final String[] CATEGORIES = {"HUD", "PvP", "Visual", "World", "Chat", "Sketchy"};
    public static final String SKETCHY = "Sketchy";

    public Mod(String id, String name, String description, HudElement element, List<Option> own, List<Option> look) {
        this(id, name, description, "HUD", element, own, look);
    }

    public Mod(String id, String name, String description, String category, HudElement element, List<Option> own, List<Option> look) {
        this.category = category;
        this.id = id;
        this.name = name;
        this.description = description;
        this.element = element;
        List<Option> all = new ArrayList<Option>(own);
        all.addAll(look);
        this.options = Collections.unmodifiableList(all);
        this.ownCount = own.size();
    }
}
