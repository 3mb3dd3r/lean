package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.TextElement;

/** Frames per second, counted from HUD frames and updated once a second. */
public final class Fps extends TextElement {
    private int frames;
    private long windowStart;
    private int fps;

    public Fps(LeanClient client) {
        super(client, "fps");
    }

    /** Called once per rendered frame. */
    public void frame() {
        frames++;
    }

    @Override
    protected void collect(Lines out) {
        long now = System.nanoTime();
        if (windowStart == 0) {
            windowStart = now;
            frames = 0;
        } else if (now - windowStart >= 1_000_000_000L) {
            fps = (int) Math.round(frames * 1e9 / (now - windowStart));
            windowStart = now;
            frames = 0;
        }
        out.add(label("FPS", Integer.toString(fps)));
    }

    @Override
    protected void sample(Lines out) {
        out.add(label("FPS", "240"));
    }
}
