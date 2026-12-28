package rotp.addons.yellowtemperance.client;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.core.api.client.render.ClothesLook;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.api.client.render.WornPose;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandOpacityPolicy;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.yellowtemperance.YellowTemperanceConfig;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.DisguisePolicy;
import rotp.addons.yellowtemperance.disguise.YellowTemperanceDisguiseState;
import rotp.addons.yellowtemperance.entity.YellowTemperanceControllerEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.WalkAnimationState;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

public final class YellowTemperanceDisguiseLayer extends RenderLayer<
        AbstractClientPlayer,
        PlayerModel<AbstractClientPlayer>> {
    private static final Map<VisualKey, LivingEntity> DUMMIES =
            new HashMap<>();
    private static final long RETRY_MILLIS = 1_000L;
    private static final Map<VisualKey, Long> RETRY_AT = new HashMap<>();
    private static final AnimFramePose WEARER_POSE = new AnimFramePose();
    // Past any summon clip, which 1.16's disguised Stand never played: it only grew in.
    private static final int BESIDE_DUMMY_AGE = 1000;
    private static ClientLevel cachedLevel;
    private static final Field SHADOW_RADIUS =
            ObfuscationReflectionHelper.findField(EntityRenderer.class, "shadowRadius");
    private static final Map<EntityRenderer<?>, Float> ORIGINAL_SHADOW = new IdentityHashMap<>();
    private static final Field ATTACK_TICK =
            ObfuscationReflectionHelper.findField(IronGolem.class, "attackAnimationTick");
    private static final Map<AbstractClientPlayer, Integer> GOLEM_SWING_END = new WeakHashMap<>();

    private final PlayerModel<AbstractClientPlayer> normalModel;
    private final PlayerModel<AbstractClientPlayer> slimModel;

    public YellowTemperanceDisguiseLayer(
            RenderLayerParent<
                    AbstractClientPlayer,
                    PlayerModel<AbstractClientPlayer>> parent,
            ModelPart normalRoot,
            ModelPart slimRoot) {
        super(parent);
        normalModel = new PlayerModel<>(normalRoot, false);
        slimModel = new PlayerModel<>(slimRoot, true);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch) {
        YellowTemperanceVisuals.RenderState state =
                YellowTemperanceVisuals.resolve(
                        player, partialTick);
        if (state == null
                || state.disguise().mode()
                        != DisguiseMode.PLAYER) {
            return;
        }
        renderPlayer(state.disguise(), player, poseStack, buffer, packedLight);
    }

    // The dispatcher draws the shadow after the player render returns. Restore it before the next wearer.
    static void restoreShadow(EntityRenderer<?> renderer) {
        Float radius = ORIGINAL_SHADOW.remove(renderer);
        if (radius != null) {
            setShadow(renderer, radius);
        }
    }

    private static void setShadow(EntityRenderer<?> renderer, float radius) {
        try {
            SHADOW_RADIUS.setFloat(renderer, radius);
        }
        catch (IllegalAccessException error) {
            throw new IllegalStateException(error);
        }
    }

    private static void copyShadow(EntityRenderer<?> renderer, EntityRenderer<?> replacement) {
        try {
            ORIGINAL_SHADOW.putIfAbsent(renderer, SHADOW_RADIUS.getFloat(renderer));
            setShadow(renderer, SHADOW_RADIUS.getFloat(replacement));
        }
        catch (IllegalAccessException error) {
            throw new IllegalStateException(error);
        }
    }

    static boolean renderEntityDisguise(
            AbstractClientPlayer player,
            PlayerRenderer renderer,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            float partialTick) {
        YellowTemperanceDisguiseState disguise = YellowTemperanceDisguiseState.of(player);
        LivingEntity dummy = dummy(disguise.mode(), disguise.disguiseId().orElse(null));
        if (dummy == null) {
            return false;
        }
        renderEntity(dummy, disguise, player, renderer.getModel(), poseStack, buffer, packedLight, partialTick);
        copyShadow(renderer, Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(dummy));
        return true;
    }

    /**
     * 1.16 YellowTemperanceRenderer: the Stand entity, at its usual place behind the user, takes the chosen Stand's
     * model in its idle pose and looks where the user looks; the user is drawn as he is. No Stand entity is needed for
     * it, so it goes on with Yellow Temperance recalled. The pose stack is at the camera's origin, as the level's
     * entities get it.
     */
    static void renderBesideStand(
            AbstractClientPlayer user,
            PoseStack poseStack,
            MultiBufferSource buffer,
            Vec3 camera,
            float partialTick) {
        if (!ClientGlobals.canSeeStands) {
            return;
        }
        YellowTemperanceVisuals.RenderState state =
                YellowTemperanceVisuals.resolve(user, partialTick);
        if (state == null
                || !(dummy(DisguiseMode.STAND, state.disguise().besideStand().orElse(null))
                        instanceof StandEntity dummy)) {
            return;
        }
        float yRot = user.getViewYRot(partialTick);
        // the same place as the Stand's box, which can be struck there
        Vec3 position = YellowTemperanceControllerEntity.besidePosition(user, partialTick);
        placeBeside(dummy, user, position);
        AnimFramePose pose = PreFrameEntityAnimCalc.getLivingPose(dummy, partialTick, true);
        AnimatedEntity animated = (AnimatedEntity) dummy;
        if (pose == null) {
            animated.jojo_ripples$setModelPose(AnimatedEntity.PoseType.UNMODIFIED, null);
        }
        animated.jojo_ripples$setModelPose(AnimatedEntity.PoseType.FINAL, pose);

        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        float scale = standTransition(
                user.tickCount + partialTick - state.disguise().besideShownTick());
        poseStack.pushPose();
        try {
            poseStack.translate(
                    position.x - camera.x,
                    position.y - camera.y,
                    position.z - camera.z);
            poseStack.scale(scale, scale, scale);
            renderStand(dummy, user, true, yRot, partialTick, poseStack, buffer,
                    dispatcher.getPackedLightCoords(dummy, partialTick));
        }
        finally {
            poseStack.popPose();
        }
    }

    // No previous position that differs: 1.16 drew this Stand with no walk or motion of its own.
    private static void placeBeside(
            StandEntity dummy, LivingEntity user, Vec3 position) {
        dummy.setPos(position.x, position.y, position.z);
        dummy.xo = position.x;
        dummy.yo = position.y;
        dummy.zo = position.z;
        dummy.xOld = position.x;
        dummy.yOld = position.y;
        dummy.zOld = position.z;
        dummy.setYRot(user.getYRot());
        dummy.yRotO = user.yRotO;
        dummy.setXRot(user.getXRot());
        dummy.xRotO = user.xRotO;
        dummy.yBodyRot = user.yBodyRot;
        dummy.yBodyRotO = user.yBodyRotO;
        dummy.yHeadRot = user.yHeadRot;
        dummy.yHeadRotO = user.yHeadRotO;
        dummy.tickCount = BESIDE_DUMMY_AGE + user.tickCount;
    }

    public static boolean canRender(
            AbstractClientPlayer player, float partialTick) {
        YellowTemperanceVisuals.RenderState state =
                YellowTemperanceVisuals.resolve(
                        player, partialTick);
        if (state == null
                || !state.disguise().isDisguised()) {
            return false;
        }
        return state.disguise().mode()
                        == DisguiseMode.PLAYER
                ? state.disguise().playerId().isPresent()
                : dummy(state.disguise().mode(),
                        state.disguise().disguiseId().orElse(null)) != null;
    }

    /**
     * A player disguise wears that player's clothes, as this client sees him wear them, and never the user's own. The user
     * still sees his own arm in first person, so the sleeve there has its shape.
     */
    @Nullable
    static ClothesLook clothesLook(
            LivingEntity wearer, boolean firstPerson) {
        YellowTemperanceVisuals.RenderState state =
                YellowTemperanceVisuals.resolve(wearer, 1.0F);
        if (!(wearer instanceof AbstractClientPlayer player)
                || state == null
                || state.disguise().mode() != DisguiseMode.PLAYER
                || state.disguise().playerId().isEmpty()) {
            return null;
        }
        PlayerSkin arms = firstPerson
                ? player.getSkin()
                : playerSkin(state.disguise());
        return ClothesLook.ofPlayer(
                state.disguise().playerId().get(),
                arms.model() == PlayerSkin.Model.SLIM);
    }

    private static PlayerSkin playerSkin(
            YellowTemperanceDisguiseState disguise) {
        Minecraft minecraft = Minecraft.getInstance();
        var connection = minecraft.getConnection();
        var info = connection != null
                ? connection.getPlayerInfo(
                        disguise.playerId().orElseThrow())
                : null;
        return info != null
                ? info.getSkin()
                : minecraft.getSkinManager().getInsecureSkin(
                        disguise.profile().orElseThrow());
    }

    static void clearCache(ClientLevel level) {
        if (cachedLevel == level) {
            clearCache();
        }
    }

    public static void clearCache() {
        ORIGINAL_SHADOW.forEach(YellowTemperanceDisguiseLayer::setShadow);
        ORIGINAL_SHADOW.clear();
        GOLEM_SWING_END.clear();
        for (LivingEntity entity : DUMMIES.values()) {
            entity.remove(Entity.RemovalReason.DISCARDED);
        }
        DUMMIES.clear();
        RETRY_AT.clear();
        cachedLevel = null;
    }

    private void renderPlayer(
            YellowTemperanceDisguiseState disguise,
            AbstractClientPlayer wearer,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight) {
        if (disguise.playerId().isEmpty()) {
            return;
        }
        PlayerSkin skin = playerSkin(disguise);
        PlayerModel<AbstractClientPlayer> model =
                skin.model() == PlayerSkin.Model.SLIM
                        ? slimModel
                        : normalModel;
        poseStack.pushPose();
        try {
            WornPose.copyToBody(wearer, getParentModel(), model);
            model.setAllVisible(true);
            ClothesLookPolicies.hideCoveredOuterLayer(model);
            VertexConsumer vertices = buffer.getBuffer(
                    ModRenderTypes.standTranslucentCull(
                            skin.texture()));
            model.renderToBuffer(
                    poseStack,
                    vertices,
                    packedLight,
                    LivingEntityRenderer.getOverlayCoords(
                            wearer, 0.0F));
        }
        finally {
            poseStack.popPose();
        }
    }

    private static void renderEntity(
            LivingEntity dummy,
            YellowTemperanceDisguiseState disguise,
            AbstractClientPlayer wearer,
            PlayerModel<AbstractClientPlayer> userModel,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            float partialTick) {
        copyFrame(wearer, dummy);
        poseStack.pushPose();
        try {
            if (disguise.mode() == DisguiseMode.STAND_SELF && dummy instanceof StandEntity stand) {
                // Pre runs after setModelProperties but before vanilla animates this shared player model.
                float walk = wearer.walkAnimation.position(partialTick);
                float speed = wearer.walkAnimation.speed(partialTick);
                float yaw = Mth.rotLerp(partialTick, wearer.yHeadRotO, wearer.yHeadRot)
                        - Mth.rotLerp(partialTick, wearer.yBodyRotO, wearer.yBodyRot);
                userModel.attackTime = wearer.getAttackAnim(partialTick);
                userModel.riding = wearer.isPassenger() && wearer.getVehicle().shouldRiderSit();
                userModel.young = wearer.isBaby();
                userModel.prepareMobModel(wearer, walk, speed, partialTick);
                userModel.setupAnim(wearer, walk, speed, wearer.tickCount + partialTick,
                        Mth.wrapDegrees(yaw), wearer.getViewXRot(partialTick));
                ((AnimatedEntity) dummy).jojo_ripples$setModelPose(
                        AnimatedEntity.PoseType.FINAL, wearerPose(userModel));
                float scale = transitionScale(disguise, wearer.tickCount + partialTick);
                poseStack.scale(scale, scale, scale);
                renderStand(stand, wearer, false, wearer.getYRot(), partialTick, poseStack, buffer, packedLight);
            }
            else {
                EntityRenderer<? super LivingEntity> renderer =
                        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(dummy);
                renderer.render(dummy, wearer.getYRot(), partialTick, poseStack, buffer, packedLight);
            }
        }
        finally {
            poseStack.popPose();
        }
    }

    // A dummy has no power user. Use the real owner's setting exactly once for the beside Stand,
    // and keep a Stand worn as the user's body opaque like the other disguises.
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void renderStand(StandEntity dummy, AbstractClientPlayer wearer, boolean beside,
            float yaw, float partialTick, PoseStack stack, MultiBufferSource buffer, int light) {
        EntityRenderer<? super StandEntity> renderer =
                Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(dummy);
        if (renderer instanceof StandEntityRenderer standRenderer) {
            StandEntityRenderState state = standRenderer.createRenderState(dummy, partialTick);
            float alpha = beside ? StandOpacityPolicy.apply(1.0F, wearer) : 1.0F;
            state.visualContext = new StandVisualContext(1.0F, alpha, alpha,
                    StandOpacityPolicy.isOwnStandUser(wearer), false, false);
            state.alpha = alpha;
            standRenderer.render(dummy, state, yaw, partialTick, stack, buffer, light);
        }
        else {
            renderer.render(dummy, yaw, partialTick, stack, buffer, light);
        }
    }

    // The renderer interpolates between the previous and current values, so the
    // previous ones must be the wearer's as well (1.16 synchronizeEntityState).
    private static void copyFrame(
            AbstractClientPlayer wearer, LivingEntity dummy) {
        dummy.setPose(wearer.getPose());
        dummy.setShiftKeyDown(wearer.isShiftKeyDown());
        dummy.setOnGround(wearer.onGround());
        dummy.setPos(wearer.getX(), wearer.getY(), wearer.getZ());
        dummy.xo = wearer.xo;
        dummy.yo = wearer.yo;
        dummy.zo = wearer.zo;
        dummy.xOld = wearer.xOld;
        dummy.yOld = wearer.yOld;
        dummy.zOld = wearer.zOld;
        dummy.setYRot(wearer.getYRot());
        dummy.yRotO = wearer.yRotO;
        dummy.setXRot(wearer.getXRot());
        dummy.xRotO = wearer.xRotO;
        dummy.yBodyRot = wearer.yBodyRot;
        dummy.yBodyRotO = wearer.yBodyRotO;
        dummy.yHeadRot = wearer.yHeadRot;
        dummy.yHeadRotO = wearer.yHeadRotO;
        dummy.tickCount = wearer.tickCount;
        dummy.attackAnim = wearer.attackAnim;
        dummy.oAttackAnim = wearer.oAttackAnim;
        dummy.swinging = wearer.swinging;
        dummy.swingingArm = wearer.swingingArm;
        dummy.swingTime = wearer.swingTime;
        if (dummy instanceof IronGolem golem) {
            // The off-level dummy never ticks and is shared by wearers. Use the wearer's clock.
            int end = GOLEM_SWING_END.getOrDefault(wearer, 0);
            if (wearer.swinging && end <= wearer.tickCount) {
                end = wearer.tickCount + 10 - Math.max(0, wearer.swingTime);
                GOLEM_SWING_END.put(wearer, end);
            }
            int remaining = Math.max(0, end - wearer.tickCount);
            try {
                ATTACK_TICK.setInt(golem, remaining);
            }
            catch (IllegalAccessException error) {
                throw new IllegalStateException(error);
            }
            golem.setAggressive(remaining > 0);
        }
        dummy.hurtTime = wearer.hurtTime;
        dummy.hurtDuration = wearer.hurtDuration;
        copyWalkAnimation(wearer.walkAnimation, dummy.walkAnimation);
    }

    // WalkAnimationState only exposes setSpeed and update; two updates land
    // its private speedOld, speed and position on the wearer's values.
    private static void copyWalkAnimation(
            WalkAnimationState from, WalkAnimationState to) {
        float speedOld = from.speed(0.0F);
        float speed = from.speed();
        to.update(from.position() - speed - to.position(), 1.0F);
        to.setSpeed(speedOld);
        to.update(speed, 1.0F);
    }

    private static AnimFramePose wearerPose(PlayerModel<?> model) {
        AnimFramePose pose = WEARER_POSE.clear();
        copyRotation(pose, "head", model.head);
        copyRotation(pose, "left_arm", model.leftArm);
        copyRotation(pose, "right_arm", model.rightArm);
        copyRotation(pose, "left_leg", model.leftLeg);
        copyRotation(pose, "right_leg", model.rightLeg);
        return pose;
    }

    private static void copyRotation(
            AnimFramePose pose, String bone, ModelPart from) {
        pose.getForModelPart(bone).rotationOffset.set(
                from.xRot, from.yRot, from.zRot);
    }

    private static float transitionScale(
            YellowTemperanceDisguiseState disguise,
            float ageInTicks) {
        return standTransition(
                ageInTicks - disguise.changedTick());
    }

    private static float standTransition(float ticksSinceChange) {
        double transitionTicks = YellowTemperanceConfig
                .DISGUISE_STAND_TRANSITION_TICKS.get();
        return Mth.clamp(
                (float) (ticksSinceChange / transitionTicks),
                0.0F,
                1.0F);
    }

    /** The dummy renderEntityDisguise draws in the user's place, or null where he is drawn as himself. */
    static LivingEntity drawnAs(LivingEntity user) {
        YellowTemperanceDisguiseState disguise = YellowTemperanceDisguiseState.of(user);
        return dummy(disguise.mode(), disguise.disguiseId().orElse(null));
    }

    private static LivingEntity dummy(
            DisguiseMode mode, ResourceLocation id) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || id == null
                || mode == DisguiseMode.NONE
                || mode == DisguiseMode.PLAYER) {
            return null;
        }
        if (cachedLevel != level) {
            clearCache();
            cachedLevel = level;
        }
        VisualKey key = new VisualKey(mode, id);
        LivingEntity cached = DUMMIES.get(key);
        if (cached != null) {
            return cached;
        }
        long now = Util.getMillis();
        if (now < RETRY_AT.getOrDefault(key, 0L)) {
            return null;
        }
        try {
            LivingEntity created = switch (mode) {
                case ENTITY -> createEntity(level, id);
                case STAND, STAND_SELF -> createStand(level, id);
                default -> null;
            };
            if (created != null) {
                RETRY_AT.remove(key);
                DUMMIES.put(key, created);
                return created;
            }
        }
        catch (RuntimeException | LinkageError ignored) {
            // The same failing type can be requested again by the HUD in this frame.
        }
        RETRY_AT.put(key, now + RETRY_MILLIS);
        return null;
    }

    private static LivingEntity createEntity(
            ClientLevel level, ResourceLocation id) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                .getOptional(id).orElse(null);
        Entity entity = type != null ? type.create(level) : null;
        return entity instanceof LivingEntity living
                ? living
                : null;
    }

    private static LivingEntity createStand(
            ClientLevel level, ResourceLocation id) {
        Object standType = JojoRegistries.DEFAULT_STANDS_REG
                .getOptional(id).orElse(null);
        if (!(standType instanceof EntityStandType entityStandType)
                || !DisguisePolicy.isAllowedStand(id, standType)) {
            return null;
        }
        Entity entity = entityStandType.getEntityType().create(level);
        if (!(entity instanceof StandEntity stand)) {
            return null;
        }
        stand.withStandType(entityStandType);
        for (int tick = 0; tick < 80; tick++) {
            stand.tick();
        }
        return stand;
    }

    private record VisualKey(
            DisguiseMode mode, ResourceLocation id) {}
}
