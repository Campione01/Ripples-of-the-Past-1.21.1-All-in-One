package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.fx.Apparition;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.JackalScene;
import rotp.addons.anubis.client.fx.LookSettings;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.SpiritLook;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;

/**
 * Puts the jackal where it belongs: behind whoever has its sword in hand, and on its way into a sword to where that sword is in this
 * very frame. So it is drawn when all beings are. Before its holder's own eyes it stands elsewhere, or they would never see it.
 * Places are counted in units, sixteenths of a block beside somebody of a player's size: to the holder's left, down, and backward.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class JackalPass {
    private static final int LAYER_ORDER = 100;
    private static final float UNITS_PER_BLOCK = 16;
    private static final float PLAYER_HEIGHT_BLOCKS = 1.8F;
    private static final float PLAYER_HALF_WIDTH_UNITS = 4.8F;
    private static final float PLAYER_EYES_UNITS = 25.92F;
    /** In the frame of a layer, whose origin is a player's neck. */
    private static final float FEET_BLOCKS = 1.501F;
    private static final float CROUCHES_UNITS = 4;

    private static final Vector3f THROAT = new Vector3f(0, -30.5F, 9.5F);
    private static final Vector3f SHADE_THROAT = new Vector3f(0, -31, 6);
    private static final float SHADE_SIZE = 0.72F;
    // Those before the holder's own eyes are for a sword in the right hand.
    private static final Vector3f OVER_THE_SHOULDER = new Vector3f(13.5F, -21.5F, -6.8F);
    private static final float OVER_THE_SHOULDER_TURN_DEGREES = 10;
    private static final Vector3f FACE_TO_FACE = new Vector3f(12, -20.5F, -33);
    private static final float FACE_TO_FACE_TURN_DEGREES = 155;
    /** The guard as the resting hand holds it before its owner's eyes: to the right, up and toward them, in blocks of the hand's picture. */
    private static final Vector3f GUARD_IN_VIEW_BLOCKS = new Vector3f(0.55F, -0.38F, -1.05F);
    /** Where the guard of a hanging right hand is, for a sword that does not tell. */
    private static final Vector3f GUARD_OF_A_HANGING_HAND = new Vector3f(-5.6F, -14.2F, -4.3F);

    /** It goes round the outside of the arm, and the farther it has got the more. */
    private static final float ROUND_THE_ARM_UNITS = 11;
    private static final float ROUND_THE_ARM_LATE = 1.6F;
    /** What is only a shade is not worth looking for in the distance, where the fog would have to cover it. */
    private static final float FAINT_WITHIN_BLOCKS = 32;

    /**
     * Somebody beside whom it is to be seen in this frame.
     *
     * @param arm the one with the sword it comes out of
     * @param ground where they stand and how they are turned, as seen from the camera, in units
     */
    private record Place(LivingEntity body, HumanoidArm arm, Matrix4f ground, int light, boolean ownEyes) {
        /** For what is written down for a sword in the right hand. */
        int side() {
            return arm == HumanoidArm.RIGHT ? 1 : -1;
        }
    }

    private static final List<Place> PLACES = new ArrayList<>();
    private static final Map<LivingEntity, Map<HumanoidArm, Vector3f>> GUARDS = new IdentityHashMap<>();
    /** Its own: what is drawn into it has to be there before the next thing is, and that is not promised of the game's. */
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

    private JackalPass() {}

    static void register() {
        LivingEntityRenderLayerExtensions.register(AnubisAddon.id("jackal"), LAYER_ORDER, JackalPass::beside);
    }

    /** Of the last frame before a level goes. */
    static void forgetAll() {
        PLACES.clear();
        GUARDS.clear();
    }

    /** A sword is drawn in somebody's hand now. */
    static void guardIsAt(LivingEntity body, HumanoidArm arm, BladeShape shape, Matrix4f toCamera) {
        if (WorldPass.isOn() && jackalOf(body) != null) {
            Vector3f root = new Vector3f(shape.cuttingLine().get(0)).sub(shape.grip());
            Vector3f guard = new Vector3f(shape.toPoint()).mul(root.dot(shape.toPoint())).add(shape.grip());
            GUARDS.computeIfAbsent(body, b -> new EnumMap<>(HumanoidArm.class)).put(arm, toCamera.transformPosition(guard));
        }
    }

    private static void beside(LivingEntityRenderLayerContext context) {
        LivingEntity body = context.entity();
        Apparition jackal = WorldPass.isOn() ? jackalOf(body) : null;
        if (jackal != null && !seesItself(body)) {
            add(body, jackal, ground(context.poseStack().last().pose(), body), context.packedLight(), false);
        }
    }

    private static void beforeOwnEyes(Camera camera) {
        LocalPlayer player = Minecraft.getInstance().player;
        Apparition jackal = player == null || !seesItself(player) ? null : jackalOf(player);
        if (jackal != null && (jackal.scene() == JackalScene.TAKES || jackal.scene() == JackalScene.TORN || jackal.scene() == JackalScene.BOWS)) {
            Matrix4f ground = new Matrix4f().rotateY(Mth.PI - camera.getYRot() * Mth.DEG_TO_RAD).rotateZ(Mth.PI).scale(1 / UNITS_PER_BLOCK)
                    .translate(0, PLAYER_EYES_UNITS, 0);
            int light = Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(player, FxTime.partialOf(player));
            add(player, jackal, ground, light, true);
        }
    }

    private static void add(LivingEntity body, Apparition jackal, Matrix4f ground, int light, boolean ownEyes) {
        InteractionHand hand = SwordHand.of(body);
        if (hand != null && standsUpright(body)) {
            InteractionHand cameFrom = jackal.scene() == JackalScene.GOES_OVER && jackal.from() != null ? jackal.from() : hand;
            PLACES.add(new Place(body, SwordHand.arm(body, cameFrom), ground, light, ownEyes));
        }
    }

    private static Apparition jackalOf(LivingEntity body) {
        var mood = Moods.known(body);
        return mood == null || mood.jackal().isGone() ? null : mood.jackal();
    }

    private static boolean seesItself(LivingEntity body) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return body == Minecraft.getInstance().player && camera.getEntity() == body && !camera.isDetached();
    }

    /** Behind somebody who lies in the air or in the water there is no place for it to stand. */
    private static boolean standsUpright(LivingEntity body) {
        Pose pose = body.getPose();
        return pose != Pose.SWIMMING && pose != Pose.FALL_FLYING && pose != Pose.SPIN_ATTACK && pose != Pose.SLEEPING && pose != Pose.DYING;
    }

    /** @param layer the frame in which a renderer draws what a body wears: its size there is the renderer's business, not ours */
    private static Matrix4f ground(Matrix4f layer, LivingEntity body) {
        Vector3f feet = layer.transformPosition(new Vector3f(0, FEET_BLOCKS, 0));
        Vector3f left = layer.transformDirection(new Vector3f(1, 0, 0)).normalize();
        Vector3f down = layer.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Vector3f back = layer.transformDirection(new Vector3f(0, 0, 1)).normalize();
        float size = body instanceof Player ? body.getScale() : body.getBbHeight() / PLAYER_HEIGHT_BLOCKS;
        float wider = Math.max(0, body.getBbWidth() / 2 * UNITS_PER_BLOCK / size - PLAYER_HALF_WIDTH_UNITS);
        return new Matrix4f(left.x, left.y, left.z, 0, down.x, down.y, down.z, 0, back.x, back.y, back.z, 0, feet.x, feet.y, feet.z, 1)
                .scale(size / UNITS_PER_BLOCK).translate(0, body.isCrouching() ? CROUCHES_UNITS : 0, wider);
    }

    // -- When all beings are drawn -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            PLACES.clear();
            GUARDS.clear();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            beforeOwnEyes(event.getCamera());
            draw(event, false);
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && !PLACES.isEmpty()) {
            // What is faint comes after water and clouds: it hides its own insides, and would hide those behind it too.
            Matrix4fStack view = RenderSystem.getModelViewStack();
            view.pushMatrix().mul(event.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            draw(event, true);
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            PLACES.clear();
            GUARDS.clear();
        }
    }

    private static void draw(RenderLevelStageEvent event, boolean faint) {
        JackalFigure figure = PLACES.isEmpty() ? null : JackalFigure.of(LookSettings.spirit());
        if (figure == null) {
            return;
        }
        for (Place place : PLACES) {
            Apparition jackal = jackalOf(place.body);
            if (jackal == null) {
                continue;
            }
            float partialTick = FxTime.partialOf(place.body);
            JackalPlay play = JackalPlay.of(jackal, figure, place.arm == HumanoidArm.LEFT, place.ownEyes, partialTick);
            if (play.isFaint() == faint && (!faint || place.ground.getTranslation(new Vector3f()).length() < FAINT_WITHIN_BLOCKS)) {
                Matrix4f stands = stand(place, jackal, figure.look(), play.carried(), partialTick, event);
                if (faint) rotp.core.client.postfx.SceneDepth.restoreMainDepth();
                figure.draw(play.pose(), stands, play.edge(), play.opacity(), play.eyes(), BUFFERS, place.light);
            }
        }
    }

    /** Where its throat is, and how it is turned. */
    private static Matrix4f stand(Place place, Apparition jackal, SpiritLook look, float carried, float partialTick,
            RenderLevelStageEvent event) {
        boolean shade = jackal.scene() == JackalScene.SHADE;
        boolean bows = jackal.scene() == JackalScene.BOWS;
        Vector3f throat = new Vector3f(shade ? SHADE_THROAT : !place.ownEyes ? THROAT : bows ? FACE_TO_FACE : OVER_THE_SHOULDER);
        throat.x *= place.side();
        if (!place.ownEyes) {
            throat.add(0, -look.standsHigherUnits(), look.standsFartherBackUnits());
        }
        float turn = shade ? jackal.turn(partialTick)
                : !place.ownEyes ? 0 : place.side() * (bows ? FACE_TO_FACE_TURN_DEGREES : OVER_THE_SHOULDER_TURN_DEGREES);
        if (carried > 0) {
            HumanoidArm into = jackal.scene() == JackalScene.GOES_OVER ? place.arm.getOpposite() : place.arm;
            throat.lerp(guard(place, into, event), carried);
            float toItsRight = into == HumanoidArm.RIGHT ? 1 : -1;
            throat.x -= toItsRight * ROUND_THE_ARM_UNITS * Mth.sin(Mth.PI * (float) Math.pow(carried, ROUND_THE_ARM_LATE));
        }
        return new Matrix4f(place.ground).translate(throat).rotateY(turn * Mth.DEG_TO_RAD)
                .scale(UNITS_PER_BLOCK * (shade ? SHADE_SIZE : 1));
    }

    private static Vector3f guard(Place place, HumanoidArm arm, RenderLevelStageEvent event) {
        Vector3f fromCamera = place.ownEyes ? guardInView(arm, event) : GUARDS.getOrDefault(place.body, Map.of()).get(arm);
        if (fromCamera == null) {
            Vector3f hanging = new Vector3f(GUARD_OF_A_HANGING_HAND);
            hanging.x *= arm == HumanoidArm.RIGHT ? 1 : -1;
            return hanging;
        }
        return new Matrix4f(place.ground).invert().transformPosition(new Vector3f(fromCamera));
    }

    /** The place in the world that lies where one sees the guard of the sword in one's own hand: that is drawn with a zoom of its own. */
    private static Vector3f guardInView(HumanoidArm arm, RenderLevelStageEvent event) {
        float wider = WorldPass.handIsWiderBy();
        Vector3f guard = new Vector3f(GUARD_IN_VIEW_BLOCKS).mul(arm == HumanoidArm.RIGHT ? wider : -wider, wider, 1);
        return event.getCamera().rotation().transform(guard);
    }
}
