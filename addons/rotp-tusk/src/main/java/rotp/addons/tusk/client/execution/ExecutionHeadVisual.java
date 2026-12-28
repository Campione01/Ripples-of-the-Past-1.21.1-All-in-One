package rotp.addons.tusk.client.execution;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.render.TuskRenderer;
import rotp.addons.tusk.client.render.TuskStandModel;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatMotion;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.core.client.standskin.StandSkin;

/**
 * 0.8.0 ExecutionHeadVisual: when the drill is through, ACT4's head comes out of the victim's far side, flies on along
 * the strike, swells and bursts in a flash of gold. It is drawn on its own (the Stand's body is gone by then) from the
 * rig's head, so it outlives the Stand's own frames.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ExecutionHeadVisual {
    private static final Set<TuskEntity> BORN = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<TuskEntity> EXPLODED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<UUID, Head> HEADS = new HashMap<>();
    private static final float BURST_LATE = 12.0F;
    @Nullable private static Level world;

    private ExecutionHeadVisual() {}

    private static Vec3 position(TuskEntity stand, LivingEntity victim, float partial, float age) {
        Vec3 direction = ExecutionTargets.strikeDirection(stand, partial);
        Vec3 center = victim.getPosition(partial).add(0.0, victim.getBbHeight() * 0.5, 0.0);
        Vec3 anchor = ExecutionCombatMotion.exitSurface(center, direction, victim.getBbWidth(), victim.getBbHeight());
        return anchor.add(direction.scale(0.75 * ExecutionCombatTiming.headProgress(age)));
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) {
            HEADS.clear();
            BORN.clear();
            EXPLODED.clear();
            world = mc.level;
        }
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = mc.level.getGameTime() + partial;
        HEADS.values().removeIf(head -> !ExecutionCombatTiming.headAlive(head.cue(now)));
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (TuskSceneIndex.live(stand) && stand.isExecutionCombat()) {
                track(mc, stand, partial, now);
            }
        }
    }

    private static void track(Minecraft mc, TuskEntity stand, float partial, double now) {
        float cue = stand.getExecutionVisualCue(partial);
        LivingEntity victim = ExecutionTargets.victim(stand);
        if (cue < ExecutionCombatTiming.HEAD_CUE) {
            BORN.remove(stand);
        } else if (ExecutionCombatTiming.headAlive(cue) && victim != null && BORN.add(stand)
                && mc.getEntityRenderDispatcher().getRenderer(stand) instanceof TuskRenderer renderer
                && renderer.getEntityModel(stand) instanceof TuskStandModel model && model.head() != null) {
            StandSkin skin = renderer.getStandSkin(stand);
            float[] scale = skin != null && skin.hasModelScale() ? skin.getModelScale() : new float[] {1.0F, 1.0F};
            HEADS.put(stand.getUUID(), new Head(model.head(), renderer.getTextureLocation(stand),
                    position(stand, victim, partial, ExecutionCombatTiming.HEAD_REVEAL_TICK),
                    ExecutionTargets.strikeDirection(stand, partial), stand.getExecutionFacingForCombat(partial),
                    scale[0], scale[1], now - (cue - ExecutionCombatTiming.HEAD_CUE)));
        }
        if (cue < ExecutionCombatTiming.BURST_CUE) {
            EXPLODED.remove(stand);
        } else if (EXPLODED.add(stand) && cue <= ExecutionCombatTiming.BURST_CUE + BURST_LATE && victim != null) {
            Vec3 p = victim.getPosition(partial).add(0.0, victim.getBbHeight() * 0.5, 0.0);
            mc.level.addParticle(ParticleTypes.FLASH, p.x, p.y, p.z, 0.0, 0.0, 0.0);
            mc.level.addParticle(TuskAddon.GOLD_IMPACT_A.get(), p.x, p.y, p.z, 0.0,
                    TuskParticleEmitter.idHigh(stand.getId()), TuskParticleEmitter.idLow(stand.getId()));
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (HEADS.isEmpty() || !WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != world) {
            return;
        }
        double now = mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Head head : HEADS.values()) {
            float cue = head.cue(now);
            if (!ExecutionCombatTiming.headAlive(cue)) {
                continue;
            }
            float age = cue - ExecutionCombatTiming.cueTicks(ExecutionCombatTiming.HEAD, 0.0F);
            Vec3 at = head.at(cue);
            float alpha = PixelFx.stepAlpha(ExecutionCombatTiming.headAlpha(age));
            if (alpha <= 0.0F || at.distanceToSqr(camera) > 16384.0) {
                continue;
            }
            ModelPart mesh = head.mesh();
            PartPose posed = mesh.storePose();
            mesh.resetPose();
            Vector3f center = center(mesh);
            Matrix4f local = new Matrix4f().translation(mesh.x / 16.0F, mesh.y / 16.0F, mesh.z / 16.0F)
                    .rotateZYX(mesh.zRot, mesh.yRot, mesh.xRot);
            float k = ExecutionCombatTiming.headScale(age);
            stack.pushPose();
            stack.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            stack.mulPose(new Matrix4f()
                    .rotateY((float) Math.toRadians(180.0F - head.yaw()))
                    .rotateX((float) (-Math.PI / 2))
                    .scale(-head.sx() * k, -head.sy() * k, head.sx() * k)
                    .translate(-center.x, -center.y, -center.z)
                    .mul(local.invert()));
            RenderType type = RenderType.entityTranslucent(head.texture());
            mesh.render(stack, buffers.getBuffer(type), 0xF000F0, OverlayTexture.NO_OVERLAY,
                    FastColor.ARGB32.colorFromFloat(alpha, 1.0F, 1.0F, 1.0F));
            buffers.endBatch(type);
            stack.popPose();
            mesh.loadPose(posed);
        }
    }

    // the middle of the head's own cubes, in blocks
    private static Vector3f center(ModelPart mesh) {
        if (mesh.cubes.isEmpty()) {
            return new Vector3f();
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (ModelPart.Cube c : mesh.cubes) {
            minX = Math.min(minX, c.minX);
            minY = Math.min(minY, c.minY);
            minZ = Math.min(minZ, c.minZ);
            maxX = Math.max(maxX, c.maxX);
            maxY = Math.max(maxY, c.maxY);
            maxZ = Math.max(maxZ, c.maxZ);
        }
        return new Vector3f((minX + maxX) / 32.0F, (minY + maxY) / 32.0F, (minZ + maxZ) / 32.0F);
    }

    private record Head(ModelPart mesh, ResourceLocation texture, Vec3 anchor, Vec3 direction, float yaw, float sx,
            float sy, double start) {
        float cue(double now) {
            return ExecutionCombatTiming.HEAD_CUE + (float) (now - start);
        }

        Vec3 at(float cue) {
            float age = cue - ExecutionCombatTiming.cueTicks(ExecutionCombatTiming.HEAD, 0.0F);
            return anchor.add(direction.scale(1.15 * ExecutionCombatTiming.headProgress(age)
                    + 0.75 * ExecutionCombatTiming.headBurst(age)));
        }
    }
}
