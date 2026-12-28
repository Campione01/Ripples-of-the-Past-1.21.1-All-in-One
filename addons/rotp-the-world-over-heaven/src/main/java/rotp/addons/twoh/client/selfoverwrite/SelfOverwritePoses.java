package rotp.addons.twoh.client.selfoverwrite;

import javax.annotation.Nullable;

import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteShows.Show;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteStance.Body;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteStance.Bone;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteStance.Joint;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteStance.Stance;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteKind;
import rotp.addons.twoh.selfoverwrite.SelfOverwritePlacement;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.HumanoidModelPostSetup;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.client.entityanim.AnimationLoader;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.compat.v1_21_4.renderstate.HumanoidRenderState;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The poses of the act, from the add-on's own clips: the user's hand on the chest and the Stand's blow. The user's clip
 * is laid over the pose Minecraft gives the body ({@link SelfOverwriteStance}); what the core plays on the player is only
 * a carrier without a real bone, which makes it draw bent limbs and yields to every action of the user's own.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class SelfOverwritePoses {
    static final ResourceLocation USER_CLIPS = TheWorldOverHeavenAddon.id("self_overwrite");
    static final ResourceLocation STAND_CLIPS = TheWorldOverHeavenAddon.id("self_overwrite_stand");
    static final String CARRIER = "follow";
    static final String CARRIER_BONE = "twoh_self_overwrite";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation OWNER = TheWorldOverHeavenAddon.id("self_overwrite");
    /** Above the poses other add-ons keep up for longer. */
    private static final int PRIORITY = 2000;
    private static final int LAYER_ORDER = 900;
    /** Nothing further from its user than this, at their scale, is their own body: a double of it, or a picture of it in a screen. */
    private static final double OWN_BODY_BLOCKS = 2.5;

    private static final AnimFramePose POSE = new AnimFramePose();
    private static final Vector3f SCRATCH = new Vector3f();
    private static boolean missingLogged;

    private SelfOverwritePoses() {}

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            AddonPlayerAnimations.register(OWNER, PRIORITY, SelfOverwritePoses::carrier);
            AddonStandAnimations.register(OWNER, PRIORITY, SelfOverwritePoses::strike);
            HumanoidModelPostSetup.register(OWNER, SelfOverwritePoses::lay);
            LivingEntityRenderLayerExtensions.register(OWNER, LAYER_ORDER, SelfOverwritePoses::findChest);
        });
    }

    @Nullable
    private static PlayerAnimationState carrier(Player player, float partialTick) {
        Show show = SelfOverwriteShows.of(player);
        return show != null && show.run().kind() == SelfOverwriteKind.CHEST && show.pose() > 0.0F
                ? new PlayerAnimationState(USER_CLIPS, CARRIER, 0.0F) : null;
    }

    @Nullable
    private static StandAnimationState strike(StandEntity stand, float partialTick) {
        LivingEntity user = stand.getUser();
        Show show = SelfOverwriteShows.of(user);
        if (show == null || show.run().kind() != SelfOverwriteKind.BLOW
                || show.moment().ticks() < 0.0F || show.moment().ticks() >= show.run().act().lengthTicks()) {
            return null;
        }
        boolean down = SelfOverwritePlacement.strikesDown(user.getBbHeight());
        return new StandAnimationState(STAND_CLIPS, show.run().act().strikeClip(down), show.moment().clipTicks());
    }

    /** After Minecraft has posed a humanoid model: the clip over it, while the core plays the carrier on this player. */
    private static void lay(LivingEntity entity, HumanoidModel<?> model) {
        Show show = SelfOverwriteShows.of(entity);
        if (show == null || !(RenderStateCrutches.currentEntityRenderState instanceof HumanoidRenderState)
                || !carried(entity) || !(model instanceof IPlayerBendModel bends) || !readClip(show)) {
            return;
        }
        boolean right = show.run().rightHand();
        ModelPart arm = right ? model.rightArm : model.leftArm;
        ModelPart free = right ? model.leftArm : model.rightArm;
        Body body = new Body();
        read(model.body, body.trunk);
        read(model.head, body.head);
        read(arm, body.arm);
        read(free, body.free);
        float gliding = entity.isFallFlying() ? Math.min(1.0F, square(entity.getFallFlyingTicks()
                + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)) / 100.0F) : 0.0F;
        SelfOverwriteStance.lay(body, SelfOverwritePoses::bone,
                new Stance(right, model.swimAmount, gliding, model.crouching), show.pose());
        write(body.head, model.head);
        model.hat.copyFrom(model.head);
        write(body.arm, arm);
        write(body.free, free);
        (right ? bends.jojo_ripples$animRightArmBend() : bends.jojo_ripples$animLeftArmBend()).xRot = body.elbow;
        bends.jojo_ripples$animTorsoBend().xRot = body.chest;
        ModelPart item = right ? bends.jojo_ripples$animRightItem() : bends.jojo_ripples$animLeftItem();
        item.resetPose();
        item.offsetPos(new Vector3f(body.item.x, body.item.y, body.item.z));
        item.offsetRotation(new Vector3f(body.item.xRot, body.item.yRot, body.item.zRot));
        show.posed = true;
    }

    /** The core plays the carrier on this entity in this frame: it does nothing of its own that has a pose. */
    static boolean carried(LivingEntity entity) {
        AnimFramePose pose = ((AnimatedEntity) entity).jojo_ripples$getModelPose(AnimatedEntity.PoseType.FINAL);
        return pose != null && pose.getIfPresent(CARRIER_BONE) != null;
    }

    private static boolean readClip(Show show) {
        String name = show.run().act().chestClip(show.run().rightHand());
        AnimationSet clips = AnimationLoader.getInstance().getAnimSet(USER_CLIPS);
        RotpAnimDefinition clip = clips == null ? null : clips.getNamedAnim(ActionAnimIdentifier.getOrCreate(name, false));
        if (clip == null) {
            if (!missingLogged) {
                missingLogged = true;
                LOGGER.warn("Self-overwrite: no clip {} in {}; the user keeps their own pose", name, USER_CLIPS);
            }
            return false;
        }
        clip.calcAnimPose(null, null, show.moment().clipTicks() / 20.0F, 1.0F, POSE, SCRATCH);
        return true;
    }

    @Nullable
    private static Bone bone(String name) {
        ModelPartFrame frame = POSE.getIfPresent(name);
        return frame == null ? null : new Bone(frame.rotationOffset.x, frame.rotationOffset.y, frame.rotationOffset.z,
                frame.positionOffset.x, frame.positionOffset.y, frame.positionOffset.z);
    }

    private static void read(ModelPart part, Joint joint) {
        joint.at(part.x, part.y, part.z).turned(part.xRot, part.yRot, part.zRot);
    }

    private static void write(Joint joint, ModelPart part) {
        part.setPos(joint.x, joint.y, joint.z);
        part.setRotation(joint.xRot, joint.yRot, joint.zRot);
    }

    private static float square(float value) {
        return value * value;
    }

    /** The drawn body says where its chest is, whatever it is doing; the first drawing of a frame is the one in the world. */
    private static void findChest(LivingEntityRenderLayerContext context) {
        LivingEntity user = context.entity();
        Show show = SelfOverwriteShows.of(user);
        if (show == null || show.chest != null || show.run().kind() == SelfOverwriteKind.BLOW
                || ClientRenderCompatibility.isIrisShadowPass()
                || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(user)
                        instanceof LivingEntityRenderer<?, ?> renderer)
                || !(renderer.getModel() instanceof HumanoidModel<?> model)) {
            return;
        }
        PoseStack stack = context.poseStack();
        if (model instanceof IPlayerBendModel bends && model instanceof IHumanoidAnimModel animated
                && animated.jojo_rippes$isPlayingAnimation()) {
            PlayerModelBends.translateToAnimHand1(model, bends, HumanoidArm.RIGHT, stack);
        }
        model.body.translateAndRotate(stack);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        SelfOverwriteLight.Place chest = SelfOverwritePlaces.onChest(stack.last().pose(), camera, show.run().rightHand(),
                user.getScale());
        if (chest.palm().distanceTo(user.getPosition(context.partialTick())) < OWN_BODY_BLOCKS * user.getScale()) {
            show.chest = chest;
        }
    }
}
