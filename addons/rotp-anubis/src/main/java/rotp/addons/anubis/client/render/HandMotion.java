package rotp.addons.anubis.client.render;

import java.util.EnumMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.client.fx.ClipTime;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Gesture;
import rotp.addons.anubis.client.fx.Moment;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;

/**
 * The sword before the eyes of the one who holds it. The game knows a single swing for whatever is in a hand; so as long as a stroke or
 * a gesture goes on, the sword follows a clip that shows the same as the body does for everybody else. Whenever nothing goes on, the
 * game holds it as it holds everything. Render thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class HandMotion {
    private static final ResourceLocation CLIPS = AnubisAddon.id("anubis_in_hand");
    private static final String BONE = "sword";
    private static final float UNITS_PER_BLOCK = 16;
    /** Where the game holds a thing, for the right hand, and how far it sinks when it is taken away. */
    private static final Vector3f HELD_AT_BLOCKS = new Vector3f(0.56F, -0.52F, -0.72F);
    private static final float SINKS_BLOCKS = 0.6F;

    private static final float TAKES_OVER_TICKS = 2;
    /** When nothing goes on any more it stays with us so long: by then the game's own swing, begun with the stroke, is over too. */
    private static final float RESTS_WITH_US_TICKS = 4;
    /** A clip ends where our own sword rests. Another is held in another way, and gets there in the last part of it. */
    private static final float COMES_TO_REST_TICKS = 3;
    /** Somebody who looked at themselves from outside in the meantime does not see the end of what they saw before. */
    private static final float FORGOTTEN_UNSEEN_TICKS = 5;
    private static final int FIT_BEGINS_TICKS = 6;
    private static final int FIT_ROUND_TICKS = 54;
    /** Of two crossed blades one is behind the other. */
    private static final float LEFT_IS_FARTHER_BLOCKS = 1 / UNITS_PER_BLOCK;

    /**
     * @param run the same as long as one thing goes on
     * @param progress grows with it, also while its clip goes round, in ticks
     * @param rests whether the clip leads back to where the sword rests
     */
    private record Motion(String clip, float clipTicks, String run, float progress, boolean rests) {
        static Motion of(String clip, float ticks) {
            return new Motion(clip, ticks, clip, ticks, true);
        }

        boolean goesOnFrom(@Nullable Motion before) {
            return before != null && run.equals(before.run) && progress > before.progress - 1;
        }
    }

    /** What one hand does. */
    private static final class Hand {
        @Nullable
        private Motion motion;
        /** Null while the game holds the sword. */
        @Nullable
        private Stance shown;
        /** From the way of the new motion to where the sword was when it began. It fades, so the motion keeps its own pace. */
        @Nullable
        private Stance late;
        private float beganAt;
        private float shownAt;

        boolean isDone(float now) {
            if (now < shownAt || now - shownAt > FORGOTTEN_UNSEEN_TICKS) {
                forget();
            }
            return shown == null || motion == null && now - beganAt >= RESTS_WITH_US_TICKS;
        }

        Stance follow(@Nullable Motion next, Stance wanted, Stance rest, float now) {
            boolean goesOn = next == null ? motion == null : next.goesOnFrom(motion);
            if (!goesOn || late == null) {
                late = (shown == null ? rest : shown).from(wanted);
                beganAt = now;
            }
            motion = next;
            shownAt = now;
            float share = Mth.clamp((now - beganAt) / (next == null ? RESTS_WITH_US_TICKS : TAKES_OVER_TICKS), 0, 1);
            shown = wanted.along(late, 1 - smooth(share));
            return shown;
        }

        /** It is held fast, wherever it is. What comes after that begins from there. */
        Stance stand(float now) {
            motion = null;
            beganAt = now;
            shownAt = now;
            return shown;
        }

        void forget() {
            motion = null;
            shown = null;
            late = null;
        }
    }

    /**
     * A sword in the hand of this player.
     *
     * @param toHand from the space of its model to where the game holds things, in blocks
     * @param frame from a sword whose edge looks along x and whose point looks along y to that of the model
     */
    private record Hold(Matrix4f toHand, Quaternionf frame, Vector3f grip) {
        @Nullable
        static Hold of(LocalPlayer player, ItemStack stack, ItemDisplayContext context, boolean leftHand) {
            BakedModel model = OurModels.isAntiqueSword(stack) ? OurModels.in(Posture.BARE, stack, player)
                    : Minecraft.getInstance().getItemRenderer().getModel(stack, player.level(), player, 0);
            PoseStack hold = new PoseStack();
            BakedModel shown = ClientHooks.handleCameraTransforms(hold, model, context, leftHand);
            hold.translate(-0.5F, -0.5F, -0.5F);
            BladeShape shape = BladeShapes.of(model, shown, stack);
            if (shape == null) {
                return null;
            }
            Vector3f flat = shape.toEdge().cross(shape.toPoint(), new Vector3f());
            Matrix3f frame = new Matrix3f(shape.toEdge(), shape.toPoint(), flat);
            return new Hold(hold.last().pose(), frame.getNormalizedRotation(new Quaternionf()), shape.grip());
        }

        /** As the game holds it. @param sinks 0 to 1 */
        Stance atRest(boolean leftHand, float sinks) {
            Matrix4f held = new Matrix4f().translate(leftHand ? -HELD_AT_BLOCKS.x : HELD_AT_BLOCKS.x, HELD_AT_BLOCKS.y - SINKS_BLOCKS * sinks,
                    HELD_AT_BLOCKS.z).mul(toHand);
            return new Stance(held.transformPosition(new Vector3f(grip)), held.getUnnormalizedRotation(new Quaternionf()).mul(frame));
        }

        /** What has to come before the item's own turn for the hand, so that it is held like this. */
        Matrix4f place(Stance stance) {
            float size = toHand.getScale(new Vector3f()).x;
            Quaternionf turn = new Quaternionf(stance.turn()).mul(new Quaternionf(frame).conjugate());
            return new Matrix4f().translate(stance.grip()).rotate(turn).scale(size).translate(new Vector3f(grip).negate())
                    .mul(new Matrix4f(toHand).invert());
        }
    }

    private static final Map<InteractionHand, Hand> HANDS = new EnumMap<>(
            Map.of(InteractionHand.MAIN_HAND, new Hand(), InteractionHand.OFF_HAND, new Hand()));
    private static final AnimFramePose POSE = new AnimFramePose();
    private static final Vector3f KEY = new Vector3f();

    private HandMotion() {}

    /** Late: a soul outside its body, or a body in another shape, has no hands to show. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.getCameraEntity() != player || player.isScoping()) {
            return;
        }
        Hand hand = HANDS.get(event.getHand());
        float partialTick = FxTime.partialOf(player);
        float now = player.tickCount + partialTick;
        boolean done = hand.isDone(now);
        Motion motion = motion(player, event.getHand(), partialTick);
        if (motion == null && done) {
            hand.forget();
            return;
        }
        // What the game still shows while it takes something else into the hand; but a sword that has only changed is the new one.
        ItemStack inHand = player.getItemInHand(event.getHand());
        boolean onlyChanged = ItemStack.isSameItem(inHand, event.getItemStack()) && !LentSword.leavesHandEmpty(inHand);
        ItemStack stack = onlyChanged ? inHand : event.getItemStack();
        if (LentSword.leavesHandEmpty(stack)) {
            // The game shows the bare arm.
            hand.forget();
            return;
        }
        boolean left = SwordHand.arm(player, event.getHand()) == HumanoidArm.LEFT;
        ItemDisplayContext context = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        Hold hold = stack.isEmpty() ? null : Hold.of(player, stack, context, left);
        if (hold == null) {
            hand.forget();
            return;
        }
        Stance rest = hold.atRest(left, event.getEquipProgress());
        Stance wanted = motion == null ? rest : inClip(motion, left, rest);
        if (wanted == null) {
            hand.forget();
            return;
        }
        Mood mood = Moods.known(player);
        boolean caught = mood != null && mood.since(Moment.CAUGHT, partialTick) >= 0 && hand.shown != null;
        event.setCanceled(true);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.mulPose(hold.place(caught ? hand.stand(now) : hand.follow(motion, wanted, rest, now)));
        mc.gameRenderer.itemInHandRenderer.renderItem(player, stack, context, left, pose, event.getMultiBufferSource(), event.getPackedLight());
        pose.popPose();
        BladeTrails.drawInHand(player, event.getHand(), event.getMultiBufferSource(), partialTick);
    }

    // -- What goes on ------------------------------------------------------------------------------------------------------------

    @Nullable
    private static Motion motion(LocalPlayer player, InteractionHand hand, float partialTick) {
        MoveView move = MoveView.of(player, partialTick);
        if (move != null) {
            return move.hand() == hand ? ofMove(move) : null;
        }
        Gesture gesture = Gesture.of(player, partialTick);
        if (gesture != null) {
            boolean ofThisHand = gesture.hand() == hand || gesture.kind() == Gesture.Kind.CROSSED;
            // The guard comes down by itself: from there the sword only goes back to rest.
            return ofThisHand && gesture.kind() != Gesture.Kind.GUARD_DOWN ? Motion.of(gesture.kind().clip(), gesture.ticks()) : null;
        }
        Mood mood = Moods.known(player);
        if (mood == null || mood.phase() != WillPhase.FIT || SwordHand.of(player) != hand) {
            return null;
        }
        float ticks = mood.phaseTicks(partialTick);
        float inClip = ticks < FIT_BEGINS_TICKS ? ticks : FIT_BEGINS_TICKS + (ticks - FIT_BEGINS_TICKS) % FIT_ROUND_TICKS;
        return new Motion("led", inClip, "led", ticks, false);
    }

    private static Motion ofMove(MoveView move) {
        float ticks = ClipTime.of(move);
        return switch (move.act()) {
            case SLASH -> Motion.of("slash" + (move.step() + 1), ticks);
            // It can end in the middle of any stroke.
            case FLURRY -> new Motion("flurry", ticks, "flurry " + move.phase(), move.phaseTicks(), true);
            case GUARD -> new Motion("guard", ticks, "guard", move.phaseTicks(), false);
            case PHASING -> Motion.of("phasing_slash", ticks);
            case DRAW_SLASH -> Motion.of("draw_slash", ticks);
            default -> throw new IllegalArgumentException("No clip for " + move.act());
        };
    }

    /** Where the clip has the sword now, or null when there is none. */
    @Nullable
    private static Stance inClip(Motion motion, boolean leftHand, Stance rest) {
        AnimationSet clips = AnimationLoader.getInstance().getAnimSet(CLIPS);
        RotpAnimDefinition clip = clips == null ? null : clips.getNamedAnim(ActionAnimIdentifier.getOrCreate(motion.clip(), false));
        if (clip == null) {
            return null;
        }
        ModelPartFrame sword = clip.calcAnimPose(null, null, motion.clipTicks() / 20, 1, POSE, KEY).getForModelPart(BONE);
        Vector3f at = new Vector3f(sword.positionOffset).mul(1, -1, 1).div(UNITS_PER_BLOCK);
        Stance stance = new Stance(at, new Quaternionf().rotationZYX(sword.rotationOffset.z, sword.rotationOffset.y, sword.rotationOffset.x));
        if (leftHand) {
            stance = stance.mirrored();
            if (motion.clip().equals(Gesture.Kind.CROSSED.clip())) {
                stance.grip().z -= LEFT_IS_FARTHER_BLOCKS;
            }
        }
        float left = clip.lengthInSeconds * 20 - motion.clipTicks();
        return motion.rests() && left < COMES_TO_REST_TICKS ? stance.toward(rest, smooth(1 - Math.max(0, left) / COMES_TO_REST_TICKS)) : stance;
    }

    private static float smooth(float share) {
        return share * share * (3 - 2 * share);
    }
}
