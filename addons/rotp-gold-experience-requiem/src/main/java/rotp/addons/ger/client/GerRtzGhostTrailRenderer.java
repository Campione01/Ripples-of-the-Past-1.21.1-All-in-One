package rotp.addons.ger.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import rotp.core.api.client.render.StandAuraFx;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.shader.core.RenderTargetState;
import rotp.core.client.util.functions.ClientUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import rotp.addons.ger.network.GerRtzPayloads.GhostTrail;
import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The golden copies of those a Return to Zero takes back, where they once stood: in the cosmos of a time erase as a trail that
 * is gone at once, in an ordinary zero on the way they are led back.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, value = Dist.CLIENT)
public final class GerRtzGhostTrailRenderer {
    private static final int PRIVATE_BUFFER_SIZE = 786_432;
    private static boolean drawingOnTheWay;

    private GerRtzGhostTrailRenderer() {}

    public static void render(
            RenderLevelStageEvent event) {
        if (event.getStage()
                        != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || GerRtzClientState.activeMode()
                        == Mode.OFF) {
            return;
        }
        boolean walkedBack = GerRtzClientState.activeMode() == Mode.NORMAL;
        Minecraft minecraft = Minecraft.getInstance();
        StartPayload active = GerRtzClientState.active();
        if (minecraft.level == null || active == null) {
            return;
        }
        float lifecycle =
                GerRtzClientState.lifecycleAlpha(
                        event.getPartialTick()
                                .getGameTimeDeltaPartialTick(
                                        true));
        if (lifecycle <= 0.0F) {
            return;
        }

        PoseStack stack = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float partialTick = event.getPartialTick()
                .getGameTimeDeltaPartialTick(true);
        float elapsed = GerRtzClientState.elapsedTicks() + partialTick;
        int presentationTicks =
                GerRtzClientState.presentationTotalTicks(active);
        int walkers = (int) active.trails().stream()
                .filter(trail -> trail.poses().size() > 1)
                .count();
        if (walkedBack && walkers == 0) {
            return;
        }
        List<Shown> shown = new ArrayList<>();
        List<Trailing> inView = new ArrayList<>();
        for (GhostTrail trail : active.trails()) {
            Entity entity = minecraft.level.getEntity(trail.entityId());
            if (entity == null
                    || entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson()) {
                continue;
            }
            if (walkedBack) {
                Vec3 bodyNow = entity.getPosition(ClientUtil.partialTick(entity));
                for (Shown copy : shown(event, entity, onTheWayBack(trail, entity, walkers, active.walkTicks(), elapsed))) {
                    if (copy.point().closerThan(camera, GerRtzGhostFade.WAY_SEEN_WITHIN_BLOCKS)) {
                        shown.add(copy.fainter(lifecycle * GerRtzGhostFade.leftBefore(copy.point().distanceTo(bodyNow))));
                    }
                }
            }
            else {
                List<Shown> copies = shown(event, entity,
                        inTheCosmos(trail, elapsed, presentationTicks, GerRtzGhostFade.MAX_COPIES));
                if (!copies.isEmpty()) {
                    inView.add(new Trailing(trail, entity, copies));
                }
            }
        }
        List<Trailing> nearestFirst = new ArrayList<>(inView);
        nearestFirst.sort(Comparator.comparingDouble(
                trailing -> trailing.body().getPosition(ClientUtil.partialTick(trailing.body())).distanceToSqr(camera)));
        int[] shares = GerRtzGhostFade.sharesInTheCosmos(inView.size());
        for (Trailing trailing : inView) {
            int share = shares[nearestFirst.indexOf(trailing)];
            List<Shown> copies = share == GerRtzGhostFade.MAX_COPIES ? trailing.copies()
                    : share == 0 ? List.of()
                    : shown(event, trailing.body(),
                            inTheCosmos(trailing.trail(), elapsed, presentationTicks, share));
            copies.forEach(copy -> shown.add(copy.fainter(lifecycle)));
        }
        if (shown.isEmpty()) {
            GerRtzDiagnostics.recordGhostDraw(0);
            return;
        }
        boolean overThePack = GerRtzPackCopy.inUse();
        Vec3 look = new Vec3(event.getCamera().getLookVector());
        boolean ghostSubmitted = false;
        RenderTargetState targetState = new RenderTargetState();
        GlStateBackup glState = new GlStateBackup();
        targetState.capture();
        RenderSystem.backupGlState(glState);
        GerRtzDiagnostics.RenderTargetSnapshot beforeState =
                captureRenderTargetState();
        PrivateBuffers.ALPHA_BLEND.setRenderTarget(
                beforeState.drawFramebuffer(),
                beforeState.readFramebuffer(),
                beforeState.viewportX(),
                beforeState.viewportY(),
                beforeState.viewportWidth(),
                beforeState.viewportHeight());
        try {
            for (Shown copy : shown) {
                Entity entity = copy.body();
                Vec3 fromEye = copy.point().subtract(camera);
                GerRtzPackCopy packCopy = overThePack
                        ? GerRtzPackCopy.of(entity.getId(), copy.index(), fromEye.dot(look), copy.alpha())
                        : null;
                MultiBufferSource buffer = packCopy != null ? packCopy : copyBuffer(
                        PrivateBuffers.ALPHA_BLEND,
                        copy.alpha());
                stack.pushPose();
                ghostSubmitted = true;
                drawingOnTheWay = walkedBack;
                try {
                    stack.translate(fromEye.x, fromEye.y, fromEye.z);
                    if (walkedBack) {
                        // The renderer turns it as the body stands now; it stood otherwise there.
                        stack.mulPose(Axis.YP.rotationDegrees(copy.turn()));
                    }
                    if (walkedBack || packCopy != null) {
                        // It would lie on the ground under the body itself, not under the copy.
                        minecraft.getEntityRenderDispatcher().setRenderShadow(false);
                    }
                    // The body's own request was used up as it was drawn itself: without this one a copy would ask
                    // for the aura of the player's settings, in place of the golden one.
                    StandAuraFx.renderAura(entity, GerRtzNormalRenderer.RTZ_AURA_COLOR, StandAuraFx.Style.NORMAL, 0.0F);
                    minecraft.getEntityRenderDispatcher().render(
                            entity,
                            0.0D,
                            0.0D,
                            0.0D,
                            entity.getYRot(),
                            ClientUtil.partialTick(entity),
                            stack,
                            buffer,
                            LightTexture.FULL_BRIGHT);
                    if (packCopy != null) {
                        packCopy.end();
                    }
                }
                finally {
                    if (walkedBack || packCopy != null) {
                        minecraft.getEntityRenderDispatcher().setRenderShadow(true);
                    }
                    drawingOnTheWay = false;
                    stack.popPose();
                }
            }
        }
        finally {
            try {
                if (ghostSubmitted) {
                    PrivateBuffers.ALPHA_BLEND.endBatch();
                }
            }
            finally {
                PrivateBuffers.ALPHA_BLEND.clearRenderTarget();
                targetState.restore();
                RenderSystem.restoreGlState(glState);
                GerRtzDiagnostics.recordGhostRenderState(
                        beforeState,
                        captureRenderTargetState());
            }
        }
        GerRtzDiagnostics.recordGhostDraw(shown.size());
    }

    /** A copy of a body where it once stood. */
    private record Copy(GhostPose pose, float alpha) {}

    /** A copy that is drawn in this frame, turned by {@code turn} degrees against the body as it stands now. */
    private record Shown(Entity body, int index, Vec3 point, float turn, float alpha) {
        private Shown fainter(float share) {
            return new Shown(body, index, point, turn, alpha * share);
        }
    }

    /** A body in the cosmos and what is in view of its trail with as many copies as it can have. */
    private record Trailing(GhostTrail trail, Entity body, List<Shown> copies) {}

    /** Those of a body's copies that stand apart and are in view. */
    private static List<Shown> shown(RenderLevelStageEvent event, Entity body, List<Copy> copies) {
        float partialTick = ClientUtil.partialTick(body);
        float bodyTurn = bodyTurn(body, partialTick);
        List<Vec3> points = copies.stream().map(copy -> copy.pose().position()).toList();
        List<Shown> shown = new ArrayList<>(copies.size());
        for (int index : GerRtzGhostFade.standingApart(points, body.getPosition(partialTick))) {
            Copy copy = copies.get(index);
            if (inView(event, body, points.get(index))) {
                shown.add(new Shown(body, index, points.get(index), bodyTurn - copy.pose().yRot(), copy.alpha()));
            }
        }
        return shown;
    }

    /** Evenly along the way, {@code most} of them at most. */
    private static List<Copy> inTheCosmos(
            GhostTrail trail, float elapsed, int presentationTicks, int most) {
        int stride = Math.max(1, (trail.poses().size() + most - 1) / most);
        // The points come newest first: the last copies are the oldest.
        int count = Math.min(most, (trail.poses().size() + stride - 1) / stride);
        List<Copy> copies = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            float alpha = GerRtzGhostFade.alpha(
                    index, count, elapsed, presentationTicks);
            if (alpha <= 0.0F) {
                break;
            }
            copies.add(new Copy(trail.poses().get(index * stride), alpha));
        }
        return copies;
    }

    private static List<Copy> onTheWayBack(
            GhostTrail trail, Entity body, int walkers, int walkTicks, float elapsed) {
        List<GhostPose> poses = trail.poses();
        double way = 0.0D;
        for (int i = 1; i < poses.size(); i++) {
            way += poses.get(i).position().distanceTo(poses.get(i - 1).position());
        }
        int count = GerRtzGhostFade.copiesOnWay(poses.size(), way, body.getBbWidth(), walkers);
        List<Copy> copies = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            int pose = GerRtzGhostFade.poseOnWay(index, count, poses.size());
            float alpha = GerRtzGhostFade.alphaOnWay(index, pose, poses.size(), walkTicks, elapsed);
            if (alpha > 0.0F) {
                copies.add(new Copy(poses.get(pose), alpha));
            }
        }
        return copies;
    }

    private static boolean inView(RenderLevelStageEvent event, Entity body, Vec3 at) {
        return event.getFrustum().isVisible(
                body.getBoundingBoxForCulling().move(at.subtract(body.position())).inflate(0.5D));
    }

    private static float bodyTurn(Entity entity, float partialTick) {
        return entity instanceof LivingEntity living
                ? Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot)
                : Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
    }

    /** A dozen copies of a player would carry their name a dozen times. */
    @SubscribeEvent
    static void onNameTag(RenderNameTagEvent event) {
        if (drawingOnTheWay) {
            event.setCanRender(TriState.FALSE);
        }
    }

    /** What one ghost copy is drawn into: the private source, at the copy's alpha, in the rewind's gold. */
    static MultiBufferSource copyBuffer(
            MultiBufferSource source, float alpha) {
        return new GerRtzGhostTint(
                AlphaMultiBufferSource.wrap(source, alpha),
                GerRtzGhostFade.red(),
                GerRtzGhostFade.green(),
                GerRtzGhostFade.blue());
    }

    private static GerRtzDiagnostics.RenderTargetSnapshot
            captureRenderTargetState() {
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        return new GerRtzDiagnostics.RenderTargetSnapshot(
                GL11.glGetInteger(
                        GL30.GL_DRAW_FRAMEBUFFER_BINDING),
                GL11.glGetInteger(
                        GL30.GL_READ_FRAMEBUFFER_BINDING),
                viewport[0],
                viewport[1],
                viewport[2],
                viewport[3]);
    }

    private static final class PrivateBuffers {
        private static final ByteBufferBuilder STORAGE =
                new ByteBufferBuilder(PRIVATE_BUFFER_SIZE);
        private static final GerRtzAlphaBlendBufferSource
                ALPHA_BLEND =
                GerRtzAlphaBlendBufferSource.over(STORAGE);
    }
}
