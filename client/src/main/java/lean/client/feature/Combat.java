package lean.client.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

/**
 * Your hits, for Combo Counter and Reach Display. A hit counts when the target you just attacked
 * shows the hurt flash; your combo resets when you get hit or stop hitting for 3 seconds.
 */
public final class Combat {
    public int combo;
    /** Reach of your last hit in blocks, or -1. */
    public float reach = -1f;
    public int reachTick;
    private Entity target;
    private int attackTick = -1000;
    private int targetHurt;
    private int selfHurt;

    public void onAttack(Minecraft mc, Entity entity, int tick) {
        if (target != entity) {
            targetHurt = entity instanceof EntityLivingBase ? ((EntityLivingBase) entity).hurtTime : 0;
        }
        target = entity;
        attackTick = tick;
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop != null && mop.entityHit == entity && mop.hitVec != null && mc.thePlayer != null) {
            Vec3 eye = mc.thePlayer.getPosition(1f);
            reach = (float) eye.distanceTo(mop.hitVec);
            reachTick = tick;
        }
    }

    public void tick(Minecraft mc, int tick) {
        if (mc.thePlayer == null) {
            combo = 0;
            target = null;
            return;
        }
        int me = mc.thePlayer.hurtTime;
        if (me > selfHurt) {
            combo = 0;
        }
        selfHurt = me;
        if (target instanceof EntityLivingBase) {
            int h = ((EntityLivingBase) target).hurtTime;
            if (h > targetHurt && tick - attackTick <= 10) {
                combo++;
            }
            targetHurt = h;
        }
        if (tick - attackTick > 60) {
            combo = 0;
            target = null;
        }
    }
}
