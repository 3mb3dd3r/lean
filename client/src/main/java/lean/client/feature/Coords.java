package lean.client.feature;

import lean.client.LeanClient;
import lean.client.hud.TextElement;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.util.MathHelper;
import net.minecraft.world.biome.BiomeGenBase;

/** Coordinates of your feet, optionally the direction you face and the biome. */
public final class Coords extends TextElement {
    private static final String ID = "coords";
    private static final String[] FACING = {"South", "West", "North", "East"};
    private static final String[] AXIS = {"+Z", "-X", "-Z", "+X"};

    public Coords(LeanClient client) {
        super(client, ID);
    }

    @Override
    protected void collect(Lines out) {
        EntityClientPlayerMP player = client.mc().thePlayer;
        String biome = null;
        if (client.profile().flag(ID, "showBiome", false)) {
            BiomeGenBase b = client.mc().theWorld.getBiomeGenForCoords(MathHelper.floor_double(player.posX), MathHelper.floor_double(player.posZ));
            biome = b != null ? b.biomeName : null;
        }
        lines(out, player.posX, player.boundingBox.minY, player.posZ, MathHelper.floor_double(player.rotationYaw * 4.0F / 360.0F + 0.5D) & 3, biome);
    }

    private void lines(Lines out, double px, double py, double pz, int facing, String biome) {
        int decimals = Math.round(client.profile().number(ID, "decimals", 0f));
        String x = format(px, decimals);
        String y = format(py, decimals);
        String z = format(pz, decimals);
        if ("stacked".equals(client.profile().text(ID, "layout", "inline"))) {
            out.add("X: " + x);
            out.add("Y: " + y);
            out.add("Z: " + z);
        } else {
            out.add("X: " + x + "  Y: " + y + "  Z: " + z);
        }
        if (client.profile().flag(ID, "showDirection")) {
            out.add("Facing: " + FACING[facing] + (client.profile().flag(ID, "showAxis", false) ? " (" + AXIS[facing] + ")" : ""));
        }
        if (biome != null) {
            out.add("Biome: " + biome);
        }
    }

    private static String format(double v, int decimals) {
        if (decimals <= 0) {
            return Integer.toString(MathHelper.floor_double(v));
        }
        return String.format(decimals == 1 ? "%.1f" : "%.2f", v);
    }

    @Override
    protected void sample(Lines out) {
        lines(out, 0.5, 64, 0.5, 2, client.profile().flag(ID, "showBiome", false) ? "Plains" : null);
    }
}
