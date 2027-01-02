package rotp.addons.ger.client;

import java.util.UUID;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import rotp.core.api.client.render.AddonPostEffect;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerFieldEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The Disabler's black ball round its user and the Stand on guard, laid over the finished picture by the scene's depth, a
 * shader pack's picture too. Whoever is inside it, the user first of all, sees it from within. When it does what is in
 * {@link GerDisablerShow}. Render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class GerDisablerPostEffect {
    private static final AddonPostEffect EFFECT = AddonPostEffect.register(
            GoldExperienceRequiemAddon.id("disabler_collapse"),
            GoldExperienceRequiemAddon.id("disabler_collapse"),
            RenderLevelStageEvent.Stage.AFTER_LEVEL,
            GerDisablerPostEffect::updateUniforms);
    private static final int END_TICKS = Mth.ceil(GerDisablerShow.END_SECONDS / GerDisablerShow.SECONDS_PER_TICK);
    /** Requiem's height at her usual size, which the ball's middle goes by. */
    private static final float STAND_HEIGHT_BLOCKS = 2.1F;
    /** The ball's middle from the user's feet: the middle of the box round the user and the Stand on guard. */
    private static final double MIDDLE_LEFT_BLOCKS = 0.445D;
    private static final double MIDDLE_BEFORE_BLOCKS = 0.345D;
    private static final double MIDDLE_UP_BLOCKS = 1.11D;

    private static int activeEntityId = -1;
    private static long activeStartTick = Long.MIN_VALUE;
    @Nullable private static UUID activeOwnerUuid;
    private static float castYaw;
    /** Of this client's running ticks since it saw the field: the level's own time is set anew by the server now and then. */
    private static int ageTicks;

    private static final Matrix4f INVERSE_VIEW_PROJECTION = new Matrix4f();
    private static final Vector3f MIDDLE = new Vector3f();
    private static final Vector4f ON_SCREEN = new Vector4f();
    private static float seconds;
    private static float standHeight = STAND_HEIGHT_BLOCKS;
    private static float pixelBlocks;
    private static boolean inside;
    private static float visibility;

    private GerDisablerPostEffect() {}

    /** Once a client tick. */
    public static void syncFromLevel() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            reset();
            return;
        }
        if (minecraft.isPaused() || !level.tickRateManager().runsNormally()) {
            return;
        }
        GerFieldEntity latest = latestField(level);
        if (latest != null
                && (latest.getId() != activeEntityId || latest.getCreatedAt() != activeStartTick)
                && latest.getOwnerUuid() != null
                && level.getPlayerByUUID(latest.getOwnerUuid()) instanceof Player owner) {
            activeEntityId = latest.getId();
            activeStartTick = latest.getCreatedAt();
            activeOwnerUuid = latest.getOwnerUuid();
            castYaw = owner.getYRot();
            ageTicks = 0;
            visibility = 0.0F;
            EFFECT.setActive(true);
        }
        else if (EFFECT.isActive() && ++ageTicks >= END_TICKS) {
            EFFECT.setActive(false);
        }
    }

    @Nullable
    private static GerFieldEntity latestField(ClientLevel level) {
        long now = level.getGameTime();
        GerFieldEntity latest = null;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof GerFieldEntity field)
                    || field.getKind() != GerFieldEntity.DISABLER
                    || field.isRemoved()
                    || field.getExpiresAt() <= now) {
                continue;
            }
            if (latest == null
                    || field.getCreatedAt() > latest.getCreatedAt()
                    || (field.getCreatedAt() == latest.getCreatedAt()
                            && field.getId() > latest.getId())) {
                latest = field;
            }
        }
        return latest;
    }

    /** Before the core runs the post chains, at the same stage: they are not told how the world was drawn. */
    public static void captureScreenTarget(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !EFFECT.isActive()) {
            return;
        }
        visibility = 0.0F;
        Minecraft minecraft = Minecraft.getInstance();
        Player owner = minecraft.level != null && activeOwnerUuid != null
                ? minecraft.level.getPlayerByUUID(activeOwnerUuid)
                : null;
        if (owner == null) {
            return;
        }
        float partialTick = ClientUtil.partialTick(event.getPartialTick(), owner);
        seconds = (ageTicks + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * GerDisablerShow.SECONDS_PER_TICK;

        StandEntity stand = GerVisuals.standOf(minecraft.level, activeOwnerUuid);
        standHeight = stand != null ? stand.getBbHeight() : STAND_HEIGHT_BLOCKS;
        Vec3 feet = new Vec3(
                Mth.lerp(partialTick, owner.xOld, owner.getX()),
                Mth.lerp(partialTick, owner.yOld, owner.getY()),
                Mth.lerp(partialTick, owner.zOld, owner.getZ()));
        Vec3 fromCamera = feet.add(fromFeet()).subtract(event.getCamera().getPosition());

        // View bobbing is in the projection: the place that every ray comes from is read back out of the matrices, and all
        // that the shader is told is measured from there.
        Matrix4f viewProjection = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        INVERSE_VIEW_PROJECTION.set(viewProjection).invert();
        Vector4f eye = INVERSE_VIEW_PROJECTION.transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
        eye.div(eye.w);
        INVERSE_VIEW_PROJECTION.translateLocal(-eye.x, -eye.y, -eye.z);
        viewProjection.transform(ON_SCREEN.set((float) fromCamera.x, (float) fromCamera.y, (float) fromCamera.z, 1.0F));
        MIDDLE.set((float) fromCamera.x - eye.x, (float) fromCamera.y - eye.y, (float) fromCamera.z - eye.z);
        float away = MIDDLE.length();
        pixelBlocks = 2.0F * away / (event.getProjectionMatrix().m11() * minecraft.getMainRenderTarget().height);
        if (!MIDDLE.isFinite() || !ON_SCREEN.isFinite() || !INVERSE_VIEW_PROJECTION.isFinite()) {
            return;
        }

        boolean ownEyes = owner == minecraft.player
                && minecraft.getCameraEntity() == owner
                && minecraft.options.getCameraType().isFirstPerson();
        inside = ownEyes || away < GerDisablerShow.radius(seconds) * standHeight;
        StandVisualContext context = GerVisuals.forOwnerUuid(minecraft.level, activeOwnerUuid, partialTick);
        visibility = ownEyes ? 1.0F : context != null ? context.effectiveAlpha() : 0.0F;
        SceneDepth.restoreMainDepth();
    }

    private static Vec3 fromFeet() {
        double size = standHeight / STAND_HEIGHT_BLOCKS;
        double yaw = Math.toRadians(castYaw);
        return new Vec3(
                MIDDLE_LEFT_BLOCKS * Math.cos(yaw) - MIDDLE_BEFORE_BLOCKS * Math.sin(yaw),
                MIDDLE_UP_BLOCKS,
                MIDDLE_BEFORE_BLOCKS * Math.cos(yaw) + MIDDLE_LEFT_BLOCKS * Math.sin(yaw)).scale(size);
    }

    private static void updateUniforms(
            PostChain postChain,
            float frameDelta,
            ClientRenderCompatibility.Snapshot compatibility) {
        var target = Minecraft.getInstance().getMainRenderTarget();
        int[] depthSize = GerRtzPackAccess.renderExtent(target.width, target.height);
        for (PostPass pass : postChain.passes) {
            // A program without the uniform gets a stand-in that takes the value and does nothing.
            EffectInstance program = pass.getEffect();
            program.safeGetUniform("InvViewProj").set(INVERSE_VIEW_PROJECTION);
            program.safeGetUniform("DepthSize").set((float) depthSize[0], (float) depthSize[1]);
            program.safeGetUniform("Middle").set(MIDDLE.x, MIDDLE.y, MIDDLE.z);
            program.safeGetUniform("OnScreen").set(ON_SCREEN.x, ON_SCREEN.y, ON_SCREEN.w);
            program.safeGetUniform("PixelBlocks").set(pixelBlocks);
            program.safeGetUniform("StandHeight").set(standHeight);
            program.safeGetUniform("FeetBelow").set((float) MIDDLE_UP_BLOCKS * standHeight / STAND_HEIGHT_BLOCKS);
            program.safeGetUniform("Radius").set(GerDisablerShow.radius(seconds) * standHeight);
            program.safeGetUniform("Dark").set(GerDisablerShow.dark(seconds));
            program.safeGetUniform("Gold").set(GerDisablerShow.gold(seconds));
            program.safeGetUniform("GoldWidth").set(GerDisablerShow.goldWidth(seconds) * standHeight);
            program.safeGetUniform("Rest").set(GerDisablerShow.rest(seconds));
            program.safeGetUniform("ElapsedTicks").set(seconds / GerDisablerShow.SECONDS_PER_TICK);
            program.safeGetUniform("Inside").set(inside ? 1.0F : 0.0F);
            program.safeGetUniform("Visibility").set(visibility);
        }
    }

    private static void reset() {
        activeEntityId = -1;
        activeStartTick = Long.MIN_VALUE;
        activeOwnerUuid = null;
        visibility = 0.0F;
        EFFECT.setActive(false);
    }
}
