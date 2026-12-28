package rotp.addons.tusk.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act1PointShot;
import rotp.addons.tusk.ability.TuskMountedAssaultAbility;
import rotp.addons.tusk.ability.TuskNailImpactAbility;
import rotp.addons.tusk.client.TuskActSkinIds;
import rotp.addons.tusk.client.breach.BreachScene;
import rotp.addons.tusk.client.execution.ExecutionCombatRender;
import rotp.addons.tusk.client.execution.ExecutionStandPose;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.LoveTrainBreachTiming;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.powersystem.entityaction.EntityActionInstance;

/**
 * Tusk's renderer: each ACT draws with its own rig from its skin package, and ACT4's chains follow its action
 * (TuskStandModel). A skin the user picked for Tusk is kept for every ACT.
 */
public final class TuskRenderer extends StandEntityRenderer<TuskEntity, TuskRenderState, TuskStandModel> {
    public TuskRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public TuskRenderState createRenderState() {
        return new TuskRenderState();
    }

    @Override
    public TuskStandModel createStandModel(LayerDefinition definition) {
        return new TuskStandModel(definition.bakeRoot());
    }

    /**
     * The four ACT textures are the same pixels (F0), so every ACT draws the Tusk skin's texture: the art inventory,
     * the art scenes and a user-picked skin all see one texture whichever ACT package supplies the rig.
     */
    @Nullable
    private static StandSkin textureSkin(@Nullable StandSkin skin) {
        if (skin == null || !TuskActSkinIds.isActPackage(skin.skinId)) {
            return skin;
        }
        StandSkin base = StandSkinsLoader.getInstance().getDefaultSkin(TuskAddon.TUSK.getId());
        return base != null ? base : skin;
    }

    @Override
    public ResourceLocation getTextureLocation(TuskRenderState state) {
        StandSkin skin = state.textureSkin != null ? state.textureSkin : state.skin;
        ResourceLocation texture = skin != null ? skin.getStandTexture(MISSING_TEXTURE) : null;
        return texture != null ? texture : MISSING_TEXTURE;
    }

    @Override
    public ResourceLocation getTextureLocation(TuskEntity entity) {
        if (RenderStateCrutches.currentEntityRenderState instanceof TuskRenderState state) {
            return getTextureLocation(state);
        }
        StandSkin skin = textureSkin(getStandSkin(entity));
        ResourceLocation texture = skin != null ? skin.getStandTexture(MISSING_TEXTURE) : null;
        return texture != null ? texture : MISSING_TEXTURE;
    }

    /**
     * 0.8.0 TuskRenderer.render: nothing while the Stand rides inside a nail; while it gathers into the shot it
     * slides toward the muzzle it leaves from.
     */
    @Override
    public void render(TuskEntity entity, float yaw, float partial, PoseStack stack, MultiBufferSource buffers,
            int light) {
        float preparation = entity.getNailPreparation(partial);
        if (entity.isNailModelHidden() || preparation >= 1.0F) {
            return;
        }
        if (entity.isExecutionStandAttached() && Minecraft.getInstance().options.getCameraType().isFirstPerson()
                && Minecraft.getInstance().getCameraEntity() == entity.getUser()) {
            return;
        }
        float[] scale = skinScale(entity);
        Matrix4f sceneRoot = null;
        if (ExecutionCombatRender.drilling(entity, partial)) {
            sceneRoot = ExecutionCombatRender.root(entity, partial, scale[0], scale[1]);
            if (sceneRoot == null) {
                return;
            }
        } else if (ExecutionStandPose.active(entity, partial)) {
            sceneRoot = ExecutionStandPose.root(entity, partial, scale[0], scale[1]);
        }
        if (sceneRoot != null) {
            // the scene gives the whole model root; undo the one the base renderer is about to apply
            Matrix4f nativeRoot = ExecutionStandPose.nativeRoot(entity, partial, scale[0], scale[1]);
            stack.pushPose();
            stack.mulPose(sceneRoot.mul(nativeRoot.invert()));
            sceneRootActive = true;
            try {
                super.render(entity, yaw, partial, stack, buffers, light);
            } finally {
                sceneRootActive = false;
                stack.popPose();
            }
            return;
        }
        LivingEntity user = entity.getUser();
        stack.pushPose();
        if (preparation > 0.0F && user != null) {
            Vec3 offset = muzzle(entity, user, partial).subtract(entity.getPosition(partial)).scale(preparation);
            stack.translate(offset.x, offset.y, offset.z);
        }
        super.render(entity, yaw, partial, stack, buffers, light);
        stack.popPose();
    }

    private boolean sceneRootActive;

    private float[] skinScale(TuskEntity entity) {
        StandSkin skin = getStandSkin(entity);
        return skin != null && skin.hasModelScale() ? skin.getModelScale() : new float[] {1.0F, 1.0F};
    }

    private static Vec3 muzzle(TuskEntity entity, LivingEntity user, float partial) {
        if (entity.isExecutionStandAttached()) {
            return ExecutionShot.muzzle(user, entity.getExecutionTicks(partial));
        }
        if (entity.getNailPhase() == 6) {
            return TuskMountedAssaultAbility.muzzle(user);
        }
        TuskState state = TuskAddon.state(user);
        return Act1PointShot.muzzle(user, state != null ? state.getFiringArm() : user.getMainArm());
    }

    /** 0.8.0 TuskRenderer.scale: the shrink into the shot, the mounted fade-in, the breach emergence, the tilts. */
    @Override
    protected void scale(TuskEntity entity, PoseStack stack, float partial) {
        super.scale(entity, stack, partial);
        if (sceneRootActive) {
            return;
        }
        float size = 1.0F - entity.getNailPreparation(partial);
        if (entity.getNailPhase() == 8) {
            float p = Mth.clamp(entity.getNailAnimationTicks(partial) / 6.0F, 0.0F, 1.0F);
            size = 0.08F + 0.92F * p * p * (3.0F - 2.0F * p);
        }
        if (entity.isLoveTrainBreach()) {
            size = LoveTrainBreachTiming.emerge(entity.getNailAnimationTicks(partial));
        }
        stack.scale(size, size, size);
        if (entity.isLoveTrainBreach()) {
            float prepare = LoveTrainBreachTiming.barragePreparation(BreachScene.age(entity, partial));
            if (prepare > 0.0F) {
                stack.translate(0.0, -1.3, 0.0);
                stack.mulPose(Axis.XP.rotationDegrees(-42.5F * prepare));
                stack.translate(0.0, 1.3, 0.0);
            }
        }
        if (entity.isExecutionCombat() && entity.executionUpward()) {
            stack.translate(0.0, -1.3, 0.0);
            stack.mulPose(Axis.XP.rotationDegrees(-42.5F));
            stack.translate(0.0, 1.3, 0.0);
        }
        int phase = entity.getNailPhase();
        if (!entity.isExecutionCombat() && (phase == 3 || phase >= 11 && !entity.isLoveTrainBreach())) {
            stack.translate(0.0, -1.15, 0.0);
            stack.mulPose(Axis.XP.rotationDegrees(phase == 3 ? 20.0F : 28.0F));
            stack.translate(0.0, 1.15, 0.0);
        }
    }

    @Override
    public void extractRenderState(TuskEntity entity, TuskRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.textureSkin = textureSkin(state.skin);
        state.act = entity.getAct();
        state.nailPhase = entity.getNailPhase();
        HumanoidArm main = entity.getMainArm();
        state.drillBlend = ExecutionCombatRender.entryBlend(entity, partialTick);
        state.combatStage = entity.getExecutionCombatStage();
        state.combatAge = entity.getNailAnimationTicks(partialTick);
        state.heavyRightHand = (entity.getPunchingHand() == InteractionHand.MAIN_HAND ? main : main.getOpposite())
                == HumanoidArm.RIGHT;
        state.chainMotion = TuskRenderState.ChainMotion.IDLE;
        state.actionPhase = null;
        state.phaseCompletion = 0.0F;
        EntityActionInstance action = entity.getCurStandAction();
        state.act4Idle = Act4IdlePose.applies(state.act, state.nailPhase, entity.isExecuting(),
                action != null || Act4IdlePose.usesItem(state.action.pose));
        if (action != null) {
            if (action.ability instanceof StandEntityBarrageAbility) {
                state.chainMotion = TuskRenderState.ChainMotion.BARRAGE;
            }
            else if (action.ability instanceof StandEntityHeavyPunchAbility
                    || action.ability instanceof StandEntityHeavyPunchChargedAbility
                    || action.ability instanceof TuskNailImpactAbility) {
                state.chainMotion = TuskRenderState.ChainMotion.HEAVY;
                state.actionPhase = action.getPhase();
                state.phaseCompletion = action.getPhaseRatio();
            }
        }
    }
}
