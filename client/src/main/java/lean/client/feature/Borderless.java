package lean.client.feature;

import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import org.lwjgl.LWJGLException;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/**
 * Borderless fullscreen for F11. Vanilla switches the monitor into an exclusive display mode,
 * which on Windows 10/11 (and more so with two monitors at different refresh rates) flickers,
 * stutters and can leave the window without keyboard focus, so Windows beeps on every key.
 * This instead turns the game window into a borderless one covering the monitor it is on:
 * the display mode never changes and alt-tab is instant.
 */
public final class Borderless {
    /** -Dlean.exclusiveFullscreen=true: vanilla's exclusive fullscreen instead. */
    public static final boolean EXCLUSIVE = Boolean.getBoolean("lean.exclusiveFullscreen");
    private static final String UNDECORATED = "org.lwjgl.opengl.Window.undecorated";
    private static int winX, winY, winW = 854, winH = 480;

    private Borderless() {}

    /** Covers the monitor the window is on; returns the new size. */
    public static int[] enter() throws LWJGLException {
        if (Display.isCreated()) {
            winX = Display.getX();
            winY = Display.getY();
            winW = Display.getWidth();
            winH = Display.getHeight();
        }
        Rectangle r = monitorAt(winX + winW / 2, winY + winH / 2);
        System.setProperty(UNDECORATED, "true");
        Display.setFullscreen(false);
        Display.setResizable(false);
        Display.setLocation(r.x, r.y);
        Display.setDisplayMode(new DisplayMode(r.width, r.height)); // recreates the window without a frame
        Display.setLocation(r.x, r.y);
        return new int[] {r.width, r.height};
    }

    /** Back to the window it was before; returns the new size. */
    public static int[] leave() throws LWJGLException {
        System.setProperty(UNDECORATED, "false");
        Display.setLocation(winX, winY);
        Display.setDisplayMode(new DisplayMode(winW, winH));
        Display.setResizable(true);
        Display.setLocation(winX, winY);
        return new int[] {winW, winH};
    }

    /** The new window does not inherit the mouse grab; take it again while in game. */
    public static void regrab() {
        Mouse.setGrabbed(false);
        Mouse.setGrabbed(true);
    }

    private static Rectangle monitorAt(int x, int y) {
        Rectangle first = null;
        try {
            GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
            for (GraphicsDevice d : env.getScreenDevices()) {
                Rectangle b = d.getDefaultConfiguration().getBounds();
                if (b.contains(x, y)) {
                    return b;
                }
                if (first == null || d == env.getDefaultScreenDevice()) {
                    first = b;
                }
            }
        } catch (Throwable ignored) {
            // no AWT screen list: fall back to the primary monitor's size
        }
        if (first != null) {
            return first;
        }
        DisplayMode m = Display.getDesktopDisplayMode();
        return new Rectangle(0, 0, m.getWidth(), m.getHeight());
    }
}
