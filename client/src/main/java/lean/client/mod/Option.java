package lean.client.mod;

import lean.client.Profile;

/**
 * One setting of a mod, stored in the mod's profile section under {@link #key}. Options only
 * describe and edit settings; features read their values once per change (see HudStyle), never
 * per frame.
 */
public abstract class Option {
    public final String key;
    public final String label;
    /** When set, the option is shown only while this toggle of the same mod is on. */
    String dependsOn;

    Option(String key, String label) {
        this.key = key;
        this.label = label;
    }

    /** Shown only while the toggle {@code key} is on. */
    public Option onlyWith(String key) {
        dependsOn = key;
        return this;
    }

    public boolean shown(Profile p, String section) {
        return dependsOn == null || p.flag(section, dependsOn, true);
    }

    /** Whether the profile sets a value other than the default. */
    public boolean changed(Profile p, String section) {
        return p.has(section, key);
    }

    public void reset(Profile p, String section) {
        p.remove(section, key);
    }

    public static class Toggle extends Option {
        public final boolean def;

        public Toggle(String key, String label, boolean def) {
            super(key, label);
            this.def = def;
        }

        public boolean get(Profile p, String section) {
            return p.flag(section, key, def);
        }

        public void set(Profile p, String section, boolean value) {
            if (value == def) {
                p.remove(section, key);
            } else {
                p.setFlag(section, key, value);
            }
        }

        @Override
        public boolean changed(Profile p, String section) {
            return get(p, section) != def;
        }
    }

    public static final class Slider extends Option {
        public final float def;
        public final float min;
        public final float max;
        public final float step;
        public final String suffix;

        public Slider(String key, String label, float def, float min, float max, float step, String suffix) {
            super(key, label);
            this.def = def;
            this.min = min;
            this.max = max;
            this.step = step;
            this.suffix = suffix;
        }

        public float get(Profile p, String section) {
            return Math.max(min, Math.min(max, p.number(section, key, def)));
        }

        public void set(Profile p, String section, float value) {
            float v = Math.round(Math.max(min, Math.min(max, value)) / step) * step;
            if (Math.abs(v - def) < step / 2f) {
                p.remove(section, key);
            } else {
                p.setNumber(section, key, v);
            }
        }

        public String format(float v) {
            String n = step >= 1f ? Integer.toString(Math.round(v)) : String.format("%.2f", v);
            return n + suffix;
        }
    }

    /** An ARGB color, with an optional rainbow (stored as {@code <key>Chroma}). */
    public static final class Color extends Option {
        /** Default color; {@link #HUD} means "the profile's HUD color". */
        public final int def;
        public final boolean alpha;
        public final boolean chroma;
        public static final int HUD = 0x00ABCDEF;

        public Color(String key, String label, int def, boolean alpha, boolean chroma) {
            super(key, label);
            this.def = def;
            this.alpha = alpha;
            this.chroma = chroma;
        }

        public int get(Profile p, String section) {
            int fallback = def == HUD ? 0xFF000000 | p.hudColor() : def;
            int c = p.color(section, key, fallback);
            return alpha ? c : 0xFF000000 | c;
        }

        public void set(Profile p, String section, int argb) {
            p.setColor(section, key, alpha ? argb : 0xFF000000 | argb);
        }

        public boolean rainbow(Profile p, String section) {
            return chroma && p.flag(section, key + "Chroma", false);
        }

        public void setRainbow(Profile p, String section, boolean on) {
            if (on) {
                p.setFlag(section, key + "Chroma", true);
            } else {
                p.remove(section, key + "Chroma");
            }
        }

        @Override
        public boolean changed(Profile p, String section) {
            return p.has(section, key) || p.has(section, key + "Chroma");
        }

        @Override
        public void reset(Profile p, String section) {
            p.remove(section, key);
            p.remove(section, key + "Chroma");
        }
    }

    /** One of a few named values. */
    public static final class Choice extends Option {
        public final String def;
        public final String[] values;
        public final String[] labels;

        public Choice(String key, String label, String def, String[] values, String[] labels) {
            super(key, label);
            this.def = def;
            this.values = values;
            this.labels = labels;
        }

        public int index(Profile p, String section) {
            String v = p.text(section, key, def);
            for (int i = 0; i < values.length; i++) {
                if (values[i].equals(v)) {
                    return i;
                }
            }
            for (int i = 0; i < values.length; i++) {
                if (values[i].equals(def)) {
                    return i;
                }
            }
            return 0;
        }

        public String get(Profile p, String section) {
            return values[index(p, section)];
        }

        public void set(Profile p, String section, int index) {
            String v = values[(index % values.length + values.length) % values.length];
            if (v.equals(def)) {
                p.remove(section, key);
            } else {
                p.setText(section, key, v);
            }
        }
    }

    public static final class Text extends Option {
        public final String def;
        public final int maxLength;

        public Text(String key, String label, String def, int maxLength) {
            super(key, label);
            this.def = def;
            this.maxLength = maxLength;
        }

        public String get(Profile p, String section) {
            return p.text(section, key, def);
        }

        public void set(Profile p, String section, String value) {
            if (value.equals(def)) {
                p.remove(section, key);
            } else {
                p.setText(section, key, value);
            }
        }
    }

    /** A key binding, stored in the profile's "keys" section like the launcher's key fields. */
    public static final class Key extends Option {
        public final String def;

        public Key(String key, String label, String def) {
            super(key, label);
            this.def = def;
        }

        public String get(Profile p) {
            return p.keyName(key);
        }

        public void set(Profile p, String keyName) {
            p.setKey(key, keyName);
        }

        @Override
        public boolean changed(Profile p, String section) {
            return !get(p).equalsIgnoreCase(def);
        }

        @Override
        public void reset(Profile p, String section) {
            p.setKey(key, def);
        }
    }
}
