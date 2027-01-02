package rotp.addons.oasis.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisAddon;

/**
 * The suit over a player's body, with its stitches as raised cubes. They are cubes of the limbs themselves and stand behind
 * the limb's own cube: the core bends a limb's cubes at the elbow and the knee, but not its child parts.
 */
public final class OasisSuitModel<T extends LivingEntity> extends PlayerModel<T> {
    public static final ModelLayerLocation WIDE = new ModelLayerLocation(OasisAddon.id("suit"), "main");
    public static final ModelLayerLocation SLIM = new ModelLayerLocation(OasisAddon.id("suit_slim"), "main");
    /** Without stitches on the legs. Leggings stand 0.4 off a leg, and these stitches would come through. */
    public static final ModelLayerLocation WIDE_UNDER_LEGGINGS = new ModelLayerLocation(OasisAddon.id("suit"), "under_leggings");
    public static final ModelLayerLocation SLIM_UNDER_LEGGINGS = new ModelLayerLocation(OasisAddon.id("suit_slim"), "under_leggings");
    /** For a skin drawn as a player's is: without our stitches, with the second layer of its own picture. */
    public static final ModelLayerLocation WIDE_LAYERED = new ModelLayerLocation(OasisAddon.id("suit"), "layered");
    public static final ModelLayerLocation SLIM_LAYERED = new ModelLayerLocation(OasisAddon.id("suit_slim"), "layered");
    /** The mud that runs over any of them. */
    public static final ModelLayerLocation WIDE_MUD = new ModelLayerLocation(OasisAddon.id("suit"), "mud");
    public static final ModelLayerLocation SLIM_MUD = new ModelLayerLocation(OasisAddon.id("suit_slim"), "mud");

    private static final int TEXTURE_SIZE = 64;
    /** How far the suit stands off the body. */
    private static final float GROWN = 0.2F;
    /** Just over a second layer, which stands 0.25 off the suit; the yarn sticks out of it. */
    private static final float MUD_GROWN = 0.5F;
    private static final String[] OUTER_PARTS = { "hat", "jacket", "left_sleeve", "right_sleeve", "left_pants", "right_pants" };
    private static final float THREAD = 0.55F;
    // How far a stitch stands off the suit: on the head and arms, over the openings, and at the waist, where leggings stand 0.5 off.
    private static final float PROUD = 0.35F;
    private static final float LACED = 0.45F;
    private static final float FLAT = 0.25F;

    /** A patch of one colour in the picture, where a player's hat would be. */
    private enum Yarn {
        RED(32), GREEN(40), DEEP_GREEN(48);

        final int u;

        Yarn(int u) {
            this.u = u;
        }
    }

    public OasisSuitModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    public static LayerDefinition createLayered(boolean slim) {
        return LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(GROWN), slim), TEXTURE_SIZE, TEXTURE_SIZE);
    }

    public static LayerDefinition createMud(boolean slim) {
        return LayerDefinition.create(withoutOuterParts(MUD_GROWN, slim), TEXTURE_SIZE, TEXTURE_SIZE);
    }

    private static MeshDefinition withoutOuterParts(float grown, boolean slim) {
        MeshDefinition mesh = PlayerModel.createMesh(new CubeDeformation(grown), slim);
        for (String outer : OUTER_PARTS) {
            mesh.getRoot().addOrReplaceChild(outer, CubeListBuilder.create(), PartPose.ZERO);
        }
        return mesh;
    }

    public static LayerDefinition create(boolean slim, boolean underLeggings) {
        MeshDefinition mesh = withoutOuterParts(GROWN, slim);
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("head", head(), PartPose.ZERO);
        root.addOrReplaceChild("body", body(), PartPose.ZERO);
        float shoulder = slim ? 2.5F : 2;
        root.addOrReplaceChild("right_arm", arm(slim, true), PartPose.offset(-5, shoulder, 0));
        root.addOrReplaceChild("left_arm", arm(slim, false), PartPose.offset(5, shoulder, 0));
        root.addOrReplaceChild("right_leg", leg(true, !underLeggings), PartPose.offset(-1.9F, 12, 0));
        root.addOrReplaceChild("left_leg", leg(false, !underLeggings), PartPose.offset(1.9F, 12, 0));
        return LayerDefinition.create(mesh, TEXTURE_SIZE, TEXTURE_SIZE);
    }

    private static CubeListBuilder skin(int u, int v, float x, float y, float z, float width, float height, float depth) {
        return CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, width, height, depth, new CubeDeformation(GROWN));
    }

    private static CubeListBuilder head() {
        CubeListBuilder head = skin(0, 0, -4, -8, -4, 8, 8, 8);
        for (int side = -1; side <= 1; side += 2) {
            front(head, Yarn.GREEN, side < 0 ? -4.2F : 3.65F, -5.3F, 3.3F, -4, PROUD);
            front(head, Yarn.DEEP_GREEN, side < 0 ? -3.45F : 2.9F, -5, 2.7F, -4, PROUD);
            side(head, Yarn.GREEN, side * 4, -5.2F, -3.5F, 3, PROUD);
            side(head, Yarn.RED, side * 4, -7.3F, -1.6F, 1.7F, PROUD);
            side(head, Yarn.RED, side * 4, -7, 1.4F, 1.7F, PROUD);
        }
        front(head, Yarn.GREEN, -0.75F, -5.4F, 1.5F, -4, PROUD);
        front(head, Yarn.GREEN, -0.3F, -4.2F, 1.2F, -4, PROUD);
        front(head, Yarn.GREEN, 0.15F, -3.3F, 1.2F, -4, PROUD);
        front(head, Yarn.RED, -THREAD / 2, -7.7F, 1.5F, -4, PROUD);
        for (float z : new float[] { -3.4F, -0.9F, 1.6F }) {
            stitch(head, Yarn.RED, -THREAD / 2, -8 - GROWN - PROUD, z, THREAD, PROUD, 1.7F);
        }
        for (float y : new float[] { -7.6F, -5.2F, -2.8F }) {
            back(head, -THREAD / 2, y, 1.7F, 4, PROUD);
        }
        return head;
    }

    private static CubeListBuilder body() {
        CubeListBuilder body = skin(16, 16, -4, 0, -2, 8, 12, 4);
        float[] laces = { -3.6F, -2, -0.3F, 1.4F, 3.05F };
        // Sewn by hand: no two begin at one height.
        float[] uneven = { 0, 0.35F, 0.1F, 0.4F, 0 };
        for (int i = 0; i < laces.length; i++) {
            front(body, Yarn.RED, laces[i], 2.9F - uneven[i], 3, -2, LACED);
            if (i % 2 == 0) {
                back(body, laces[i], 2.5F + uneven[i], 3, 2, LACED);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            side(body, Yarn.RED, side * 4, 2.8F, -0.3F, 3, LACED);
            side(body, Yarn.RED, side * 4, 6.9F, -0.3F, 1.7F, FLAT);
            side(body, Yarn.RED, side * 4, 9.4F, -0.3F, 1.7F, FLAT);
        }
        back(body, -0.3F, 0.5F, 1.7F, 2, PROUD);
        back(body, -0.3F, 6.9F, 1.7F, 2, FLAT);
        back(body, -0.3F, 9.4F, 1.7F, 2, FLAT);
        return body;
    }

    private static CubeListBuilder arm(boolean slim, boolean right) {
        int width = slim ? 3 : 4;
        float x = right ? 1 - width : -1;
        CubeListBuilder arm = skin(right ? 40 : 32, right ? 16 : 48, x, -2, -2, width, 12, 4);
        float outside = right ? x : x + width;
        for (float y : new float[] { -1.6F, 1, 3.6F }) {
            side(arm, Yarn.RED, outside, y, -0.3F, 1.8F, PROUD);
        }
        for (float wrist : slim ? new float[] { 0.35F, 2.1F } : new float[] { 0.55F, 2.9F }) {
            front(arm, Yarn.RED, x + wrist, 6.2F, 2.4F, -2, PROUD);
            back(arm, x + wrist, 6.2F, 2.4F, 2, PROUD);
        }
        side(arm, Yarn.RED, outside, 6.2F, -0.3F, 2.4F, PROUD);
        return arm;
    }

    private static CubeListBuilder leg(boolean right, boolean sewn) {
        CubeListBuilder leg = skin(right ? 0 : 16, right ? 16 : 48, -2, 0, -2, 4, 12, 4);
        if (!sewn) {
            return leg;
        }
        for (float y : new float[] { 0.6F, 3.2F, 5.8F, 8.4F }) {
            side(leg, Yarn.RED, right ? -2 : 2, y, -0.3F, 1.8F, FLAT);
        }
        for (float y : new float[] { 1.6F, 4.6F, 7.6F }) {
            back(leg, -0.3F, y, 1.8F, 2, FLAT);
        }
        return leg;
    }

    private static void front(CubeListBuilder part, Yarn yarn, float x, float y, float length, float face, float proud) {
        stitch(part, yarn, x, y, face - GROWN - proud, THREAD, length, proud);
    }

    private static void back(CubeListBuilder part, float x, float y, float length, float face, float proud) {
        stitch(part, Yarn.RED, x, y, face + GROWN, THREAD, length, proud);
    }

    /** @param face the outer side of the part, below 0 on the wearer's right */
    private static void side(CubeListBuilder part, Yarn yarn, float face, float y, float z, float length, float proud) {
        stitch(part, yarn, face < 0 ? face - GROWN - proud : face + GROWN, y, z, proud, length, THREAD);
    }

    private static void stitch(CubeListBuilder part, Yarn yarn, float x, float y, float z, float width, float height, float depth) {
        part.texOffs(yarn.u, 0).addBox(x, y, z, width, height, depth);
    }
}
