package rotp.addons.anubis.client.render;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.ClientHooks;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.Moment;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.Strokes;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.addons.anubis.compat.SlashBladeKind;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.powersystem.entityaction.ActionPhase;

/**
 * Whatever is drawn in somebody's hand comes through here, in first and third person, for players, creatures and Stands: what the
 * spirit does to a sword is added to the game's own drawing of it, and everything else passes untouched.
 */
public final class SwordPaint {
    /** Our own light sets out when the blade begins to leave its scabbard. */
    private static final float DRAWN_LIGHT_FROM_TICKS = 2;
    /** So long it is on its way from the ground into the hand. */
    private static final float TAKEN_UP_LIGHT_FROM_TICKS = 3;
    private static final float FIT_LIGHTS_APART_TICKS = 12;

    private SwordPaint() {}

    /**
     * @param body whose hand it is
     * @param model the item's model, not yet turned for the hand
     * @param usual draws the model it is given as the game would, with {@code pose} as it is then
     */
    public static void draw(LivingEntity body, ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay, BakedModel model, Consumer<BakedModel> usual) {
        if (isInHand(context) && LentSword.leavesHandEmpty(stack)) {
            return;
        }
        boolean livesHere = OurModels.livesIn(stack);
        if (livesHere && isInHand(context) && BladeBonds.isUnseen(body)) return;
        boolean ours = OurModels.isOurs(stack);
        if (!livesHere && !ours && !isCrossed(body, stack) || SwordStacks.isLent(stack) || !isInHand(context)) {
            usual.accept(model);
            return;
        }
        InteractionHand hand = (leftHand ? HumanoidArm.LEFT : HumanoidArm.RIGHT) == body.getMainArm()
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        float partialTick = FxTime.partialOf(body);
        Mood mood = Moods.of(body);
        MoveView move = SwordHand.move(body, hand, partialTick);
        Posture posture = OurModels.isAntiqueSword(stack) ? Posture.inHand(body, stack, mood, move, partialTick) : Posture.BARE;
        BakedModel seen = OurModels.isAntiqueSword(stack) && posture != Posture.onStack(stack) ? OurModels.in(posture, stack, body) : model;

        PoseStack hold = new PoseStack();
        BakedModel shown = ClientHooks.handleCameraTransforms(hold, seen, context, leftHand);
        hold.translate(-0.5F, -0.5F, -0.5F);
        BladeShape shape = BladeShapes.of(seen, shown, stack);
        if (shape == null) {
            SolidSword drawn = livesHere && !ours ? selfDrawn(stack, context, seen, shown) : null;
            if (drawn != null) {
                pose.pushPose();
                pose.mulPose(hold.last().pose());
                BladeShade.note(drawn, context.firstPerson(), context.firstPerson(), mood.shadeOut(partialTick), 1, mood.ticks(partialTick),
                        pose.last(), buffers, light);
                BladeCoats.draw(body, drawn, 1, pose.last(), buffers, light, context.firstPerson());
                pose.popPose();
            }
            if (!livesHere || !BareSlashBlade.draw(body, stack, pose, buffers, light)) {
                SlashBladeLight.during(body, context.firstPerson(), () -> usual.accept(seen));
            }
            return;
        }
        Matrix4f toHand = hold.last().pose();
        pose.pushPose();
        Matrix4f sway = livesHere || isCrossed(body, stack)
                ? BladeSway.turn(body, shape, mood, context.firstPerson(), partialTick, new Matrix4f(pose.last().pose()).mul(toHand)) : null;
        if (sway != null) {
            pose.mulPose(new Matrix4f(toHand).mul(sway).mul(new Matrix4f(toHand).invert()));
        }
        boolean bare = posture == Posture.BARE && Hosts.kindOf(stack).isBare(stack);
        pose.pushPose();
        pose.mulPose(toHand);
        if (livesHere && !ours && bare) {
            BladeShade.note(shape, context.firstPerson(), context.firstPerson(), mood.shadeOut(partialTick),
                    LooseSteel.wholeUntil(mood, move, partialTick), mood.ticks(partialTick), pose.last(), buffers, light);
        }
        boolean drawn = livesHere && bare
                && LooseSteel.draw(shape, stack, mood, move, pose, buffers, light, overlay, partialTick);
        pose.popPose();
        if (!drawn) {
            usual.accept(seen);
        }
        pose.mulPose(toHand);
        if (!context.firstPerson()) {
            JackalPass.guardIsAt(body, leftHand ? HumanoidArm.LEFT : HumanoidArm.RIGHT, shape, pose.last().pose());
        }
        if (livesHere || ours) {
            float run = livesHere ? run(mood, ours, move, Strokes.since(body, hand, partialTick), partialTick) : -1;
            BladeLights.draw(shape, mood, BladeLights.View.of(stack, bare, run), pose.last(), buffers, light, overlay, partialTick);
        }
        if (livesHere && bare) {
            BladeCoats.draw(body, shape, LooseSteel.wholeUntil(mood, move, partialTick), pose.last(), buffers, light, context.firstPerson());
        }
        if (livesHere || SwordHand.of(body) == null) {
            BladePlace.note(body, stack, shape, pose.last().pose(), context.firstPerson());
        }
        boolean beforeOwnEyes = context.firstPerson() || StandEyes.seeHandsOf(body);
        if (livesHere && move != null) {
            Slits.follow(body, move, shape, pose.last().pose(), beforeOwnEyes, partialTick);
        }
        if (livesHere && bare) {
            BladeTrails.sample(body, hand, shape, pose.last().pose(), beforeOwnEyes, light, partialTick);
        }
        pose.popPose();
    }

    /**
     * The second blade of a sword in a frame, where nobody has it. What the game draws of the sword comes besides.
     *
     * @param pose as it is when the game begins to draw the thing in the frame
     */
    public static void noteShadeInFrame(ItemStack stack, PoseStack pose, int light, BakedModel model) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !OurModels.livesIn(stack) || OurModels.isOurs(stack) || !Hosts.kindOf(stack).isBare(stack)) {
            return;
        }
        noteShadeAlone(stack, ItemDisplayContext.FIXED, model, level.getGameTime(), pose, light);
    }

    /**
     * The second blade of a bare sword that nobody has and the game draws as any other thing.
     *
     * @param pose as it is when the game begins to
     */
    static void noteShadeAlone(ItemStack stack, ItemDisplayContext context, BakedModel model, float ticks, PoseStack pose, int light) {
        pose.pushPose();
        BakedModel shown = ClientHooks.handleCameraTransforms(pose, model, context, false);
        pose.translate(-0.5F, -0.5F, -0.5F);
        BladeShape shape = BladeShapes.of(model, shown, stack);
        ShadeForm.Sword sword = shape != null ? shape : selfDrawn(stack, context, model, shown);
        if (sword != null) {
            BladeShade.noteAlone(sword, ticks, pose.last(), light);
        }
        pose.popPose();
    }

    /** Null for a sword whose model has faces of its own, and for those of SlashBlade: {@link SlashBladeLight} knows more about them. */
    @Nullable
    private static SolidSword selfDrawn(ItemStack stack, ItemDisplayContext context, BakedModel model, BakedModel shown) {
        boolean isSlashBlades = Hosts.kindOf(stack) instanceof SlashBladeKind || SelfDrawnSword.isSlashBlades(stack);
        return shown.isCustomRenderer() && !isSlashBlades ? SelfDrawnShapes.of(stack, context, model) : null;
    }

    /**
     * How far the cold light has got along the edge, 0 to 1, or anything else when none runs. Along our own it runs when the blade comes
     * out, of its scabbard or of the ground. A sword that is not its own has no stone to show anything with: there it runs in every stroke,
     * when the blade turns to the one it wants, again and again around a fit, and one last time when the spirit has been tamed.
     *
     * @param strokeTicks since the blade began to cut, or less than 0
     */
    static float run(Mood mood, boolean ours, @Nullable MoveView move, float strokeTicks, float partialTick) {
        float takenUp = mood.since(Moment.TAKEN_UP, partialTick) - TAKEN_UP_LIGHT_FROM_TICKS;
        if (ours) {
            float since = move != null && move.act() == HolderAct.DRAW_SLASH
                    ? move.phase() == ActionPhase.RECOVERY ? move.phaseTicks() : -1
                    : Math.max(takenUp, mood.since(Moment.DRAWN, partialTick) - DRAWN_LIGHT_FROM_TICKS);
            return since / ColdLight.TICKS;
        }
        float fitComing = mood.since(Moment.FIT_COMING, partialTick);
        float[] beginnings = {
                strokeTicks,
                takenUp,
                mood.since(Moment.DRAWN, partialTick),
                mood.sincePull(partialTick),
                mood.since(Moment.TAMED, partialTick) - BladeLights.TAMED_STONE_SHINES_AFTER_TICKS,
                fitComing >= 0 ? fitComing % FIT_LIGHTS_APART_TICKS : -1,
                mood.phase() == WillPhase.FIT ? mood.phaseTicks(partialTick) % FIT_LIGHTS_APART_TICKS : -1};
        for (float since : beginnings) {
            if (since >= 0 && since <= ColdLight.TICKS) {
                return since / ColdLight.TICKS;
            }
        }
        return -1;
    }

    /** Whether this is one of two swords in the same pair of hands between which the spirit goes over now. */
    private static boolean isCrossed(LivingEntity body, ItemStack stack) {
        Mood mood = Moods.known(body);
        return mood != null && mood.since(Moment.CROSSING, 0) >= 0 && (OurModels.livesIn(stack) || Hosts.canHost(stack));
    }

    private static boolean isInHand(ItemDisplayContext context) {
        return context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }
}
