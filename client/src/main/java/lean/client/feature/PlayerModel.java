package lean.client.feature;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;

/**
 * The 1.8 player model for 64x64 skins: the left arm and leg get their own texture, slim (Alex)
 * skins get 3-pixel arms, and the second layer (jacket, sleeves, pants) is drawn over the body.
 * Each second-layer box is added to its limb, so it lands in the limb's display list and a
 * player costs the same draw calls as with the vanilla model. The cape keeps its 64x32 texture.
 */
public final class PlayerModel extends ModelBiped {
    private static final float WEAR = 0.25f;

    public PlayerModel(boolean slim) {
        super(0f, 0f, 64, 64);
        bipedCloak = new ModelRenderer(this, 0, 0).setTextureSize(64, 32);
        bipedCloak.addBox(-5f, 0f, -1f, 10, 16, 1, 0f);
        int arm = slim ? 3 : 4;
        float armY = slim ? 2.5f : 2f;

        bipedBody.setTextureOffset(16, 32);
        bipedBody.addBox(-4f, 0f, -2f, 8, 12, 4, WEAR);

        if (slim) {
            bipedRightArm = new SlimRightArm(this, 40, 16);
            bipedRightArm.addBox(-2f, -2f, -2f, 3, 12, 4, 0f);
            bipedRightArm.setRotationPoint(-5f, armY, 0f);
        }
        bipedRightArm.setTextureOffset(40, 32);
        bipedRightArm.addBox(slim ? -2f : -3f, -2f, -2f, arm, 12, 4, WEAR);

        bipedLeftArm = new ModelRenderer(this, 32, 48);
        bipedLeftArm.addBox(-1f, -2f, -2f, arm, 12, 4, 0f);
        bipedLeftArm.setTextureOffset(48, 48);
        bipedLeftArm.addBox(-1f, -2f, -2f, arm, 12, 4, WEAR);
        bipedLeftArm.setRotationPoint(5f, armY, 0f);

        bipedRightLeg.setTextureOffset(0, 32);
        bipedRightLeg.addBox(-2f, 0f, -2f, 4, 12, 4, WEAR);

        bipedLeftLeg = new ModelRenderer(this, 16, 48);
        bipedLeftLeg.addBox(-2f, 0f, -2f, 4, 12, 4, 0f);
        bipedLeftLeg.setTextureOffset(0, 48);
        bipedLeftLeg.addBox(-2f, 0f, -2f, 4, 12, 4, WEAR);
        bipedLeftLeg.setRotationPoint(1.9f, 12f, 0f);
    }

    /** As in 1.8: the held item sits one pixel further out on a slim arm. */
    private static final class SlimRightArm extends ModelRenderer {
        SlimRightArm(ModelBase model, int u, int v) {
            super(model, u, v);
        }

        @Override
        public void postRender(float scale) {
            rotationPointX += 1f;
            super.postRender(scale);
            rotationPointX -= 1f;
        }
    }
}
