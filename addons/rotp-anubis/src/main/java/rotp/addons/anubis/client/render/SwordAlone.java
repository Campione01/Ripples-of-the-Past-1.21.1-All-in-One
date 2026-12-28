package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ClientHooks;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.host.Hosts;

/**
 * A sword in nobody's hand, or a piece of one, as large as in a hand: in the air, in the ground or on it. What the game draws of it,
 * the light the spirit gives it, and the line round it when somebody looks at it who could take it up.
 */
final class SwordAlone {
    /** How it stays where it has come down or been set down. */
    enum Rest {
        /** Bare: its point is in the ground, and it leans back to where it came from. */
        STANDS,
        /** In its scabbard: the end of that is on the ground, and its mouth against something. */
        LEANS,
        /** In its scabbard, flat on the ground. */
        LIES;

        /** How far it has turned over when it comes to rest so. */
        float turnDegrees(ItemStack sword) {
            return this != STANDS ? 0
                    : 90 - (Hosts.partOf(sword) == SwordPart.HILT ? SwordForm.STUMP_LEANS_DEGREES : SwordForm.LEANS_DEGREES);
        }
    }

    /**
     * How it is in the air or on the ground.
     *
     * @param rest how it is or will be there
     * @param yawDegrees which way its point goes or has gone, as for every being
     * @param turnDegrees how far it has turned over that way: 0 when it is level, 90 with its point straight down; not asked of one that
     *            leans
     * @param settled 0 in the air, with its middle where the thing is that it is in the world, 1 where it stays
     */
    record Attitude(Rest rest, float yawDegrees, float turnDegrees, float settled) {}

    /** @param lies from the space of the model to the place of the thing it is in the world */
    record Placed(BakedModel model, BladeShape shape, Matrix4f lies) {
        Vec3 inWorld(Entity where, Vector3f inModel) {
            return where.position().add(new Vec3(lies.transformPosition(new Vector3f(inModel))));
        }
    }

    private SwordAlone() {}

    /**
     * Draws it, with the place of the thing it is in the world at the zero of {@code pose}.
     *
     * @param ageTicks for a sword that draws itself, and for what drifts in the glass behind another
     */
    static void draw(ItemStack sword, Entity where, Attitude attitude, BladeLights.View view, float ageTicks, PoseStack pose,
            MultiBufferSource buffers, int light) {
        Placed placed = place(sword, where, attitude);
        boolean hasShade = view.livesHere() && !view.ours() && view.bare();
        if (placed == null) {
            SelfDrawnSword.draw(sword, where, attitude, hasShade, ageTicks, pose, buffers, light);
            return;
        }
        pose.pushPose();
        pose.mulPose(placed.lies);
        if (hasShade) {
            BladeShade.noteAlone(placed.shape, ageTicks, pose.last(), light);
        }
        pose.pushPose();
        // The game's own drawing takes the middle of a model for its zero.
        pose.translate(0.5F, 0.5F, 0.5F);
        Minecraft.getInstance().getItemRenderer().render(sword, ItemDisplayContext.NONE, false, pose, buffers, light, OverlayTexture.NO_OVERLAY,
                placed.model);
        pose.popPose();
        BladeLights.draw(placed.shape, Mood.ASLEEP, view, pose.last(), buffers, light, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    /** The line the game draws round a block one looks at, round this. */
    static void outline(ItemStack sword, Entity where, Attitude attitude, PoseStack pose, VertexConsumer lines) {
        Placed placed = place(sword, where, attitude);
        if (placed == null) {
            SelfDrawnSword.outline(sword, attitude, pose, lines);
            return;
        }
        pose.pushPose();
        pose.mulPose(placed.lies);
        Contour.draw(placed.shape, pose.last(), lines);
        pose.popPose();
    }

    /** Null for a sword that draws itself. */
    @Nullable
    static Placed place(ItemStack sword, Entity where, Attitude attitude) {
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(sword, where.level(), null, where.getId());
        BakedModel shown = ClientHooks.handleCameraTransforms(new PoseStack(), model, ItemDisplayContext.NONE, false);
        BladeShape shape = BladeShapes.of(model, shown, sword);
        return shape == null ? null : new Placed(model, shape, lies(shape, attitude, Hosts.partOf(sword), where.getBbHeight() / 2));
    }

    /** @param middleBlocks how high in the thing it is in the world its middle is while it is in the air */
    static Matrix4f lies(BladeShape shape, Attitude attitude, SwordPart part, float middleBlocks) {
        float size = shape.sizeInHand();
        Matrix3f turned = turned(shape, attitude);
        Vector3f middle = new Vector3f(shape.grip()).lerp(shape.point(), 0.5F);
        Vector3f fromPoint = turned.transform(new Vector3f(middle).sub(shape.point())).mul(size);
        Vector3f stays = switch (attitude.rest) {
            case STANDS -> turned.transform(new Vector3f(shape.toPoint()))
                    .mul(SwordForm.inTheGroundShare(part) * shape.grip().distance(shape.point()) * size).add(fromPoint);
            case LEANS -> fromPoint.sub(0, SwordForm.SCABBARD_IN_THE_SAND_BLOCKS, 0);
            case LIES -> new Vector3f(0, shape.halfThickBlocks() * size, 0);
        };
        Vector3f at = new Vector3f(0, middleBlocks, 0).lerp(stays, attitude.settled);
        return new Matrix4f().translation(at).mul(new Matrix4f(turned)).scale(size).translate(middle.negate());
    }

    /** From the directions of the model to those of the world. */
    private static Matrix3f turned(BladeShape shape, Attitude attitude) {
        Vector3f toPoint = direction(attitude.yawDegrees, -attitude.turnDegrees);
        Vector3f toEdge = direction(attitude.yawDegrees, -attitude.turnDegrees - 90);
        if (attitude.rest == Rest.LIES) {
            toEdge = new Vector3f(0, 1, 0).cross(direction(attitude.yawDegrees, 0));
        } else if (attitude.rest == Rest.LEANS) {
            float hiltYaw = attitude.yawDegrees + 180;
            float rolled = SwordForm.SCABBARD_ROLLED_DEGREES * Mth.DEG_TO_RAD;
            Vector3f toMouth = direction(hiltYaw, SwordForm.SCABBARD_UP_DEGREES);
            Vector3f below = direction(hiltYaw, SwordForm.SCABBARD_UP_DEGREES - 90).mul(Mth.cos(rolled))
                    .add(direction(hiltYaw + 90, 0).mul(Mth.sin(rolled)));
            // It is bent, so its mouth is not on the line from its end to the hand.
            Vector3f mouth = shape.middle(0).sub(shape.point()).normalize();
            float back = -mouth.dot(shape.toPoint());
            float aside = mouth.dot(shape.toEdge());
            toPoint = new Vector3f(below).mul(aside).sub(new Vector3f(toMouth).mul(back)).normalize();
            toEdge = toMouth.mul(aside).add(below.mul(back)).normalize();
        }
        return new Matrix3f(toPoint, toEdge, new Vector3f(toPoint).cross(toEdge))
                .mul(new Matrix3f(shape.toPoint(), shape.toEdge(), shape.across()).transpose());
    }

    private static Vector3f direction(float yawDegrees, float upDegrees) {
        float yaw = yawDegrees * Mth.DEG_TO_RAD;
        float up = upDegrees * Mth.DEG_TO_RAD;
        return new Vector3f(-Mth.sin(yaw) * Mth.cos(up), Mth.sin(up), Mth.cos(yaw) * Mth.cos(up));
    }
}
