package rotp.addons.tusk.client.execution;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.ShaderPacks;
import rotp.addons.tusk.client.fx.TuskRenderTypes;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.core.client.util.functions.ClientUtil;

/**
 * 0.8.0 ExecutionBurstBubble, on a pixel grid: a pink shell closes round the victim while the drill turns in it, and
 * bursts outward when the head comes through. Sixteen flat bands facing the camera, a fill and a glowing rim, every
 * tier of opacity in quarter steps.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ExecutionBurstBubble {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final int BANDS = 16;
    private static final float BURST_TICKS = 9.0F;
    private static final float FLASH_VIEW_SCALE = 0.99975586F;
    private static final Vector3f ORIGIN = new Vector3f();
    private static final Map<UUID, Shell> SHELLS = new HashMap<>();
    // scratch reused every frame: the stands seen, the shells drawn, and their lit cells (x, y, band)
    private static final Set<UUID> ACTIVE = new HashSet<>();
    private static final List<Shell> DRAWN = new ArrayList<>();
    private static float[] cellX = new float[2048];
    private static float[] cellY = new float[2048];
    private static int[] cellBand = new int[2048];
    private static int cells;
    @Nullable private static Level world;

    private ExecutionBurstBubble() {}

    static float initialRadius(float height, float width) {
        return Math.max(0.38F, Math.max(height * 0.28F, width * 0.38F));
    }

    static float expansion(float age) {
        float p = Math.max(0.0F, Math.min(1.0F, age / BURST_TICKS));
        return 1.0F + 3.0F * (1.0F - (1.0F - p) * (1.0F - p));
    }

    private static float interior(float radial) {
        float p = Math.max(0.0F, Math.min(1.0F, (radial - 0.65F) / 0.2F));
        return 1.0F - p * p * (3.0F - 2.0F * p);
    }

    private static float opacity(float radial) {
        float edge = (float) Math.exp(-Math.pow((radial - 0.9) / 0.065, 2.0));
        float fade = Math.max(0.0F, Math.min(1.0F, (1.0F - radial) / 0.025F));
        return (0.13F + 0.15F * interior(radial) + 0.58F * edge) * fade;
    }

    private static int color(float radial) {
        float gain = interior(radial);
        return (245 + (int) (10.0F * gain)) << 16 | (91 + (int) (51.0F * gain)) << 8 | 184 + (int) (26.0F * gain);
    }

    private static float burstOpacity(float age) {
        if (age < 0.0F) {
            return 0.5F;
        }
        float p = Math.max(0.0F, Math.min(1.0F, (age - 5.0F) / 4.0F));
        return 0.68F * (1.0F - p * p * (3.0F - 2.0F * p));
    }

    /** The shells keep the level's victims; no level stage is drawn on the title screen to clear them. */
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SHELLS.clear();
        world = null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) {
            SHELLS.clear();
            world = mc.level;
        }
        if (mc.level == null || mc.player == null || SHELLS.isEmpty() && TuskSceneIndex.stands().isEmpty()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = mc.level.getGameTime() + partial;
        ACTIVE.clear();
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (TuskSceneIndex.live(stand) && stand.isExecutionCombat() && !stand.isInvisibleTo(mc.player)) {
                follow(stand, partial, now, ACTIVE);
            }
        }
        SHELLS.entrySet().removeIf(e -> e.getValue().burst >= 0.0 ? now - e.getValue().burst >= BURST_TICKS
                : !ACTIVE.contains(e.getKey()));
        if (SHELLS.isEmpty()) {
            return;
        }
        Camera camera = event.getCamera();
        DRAWN.clear();
        cells = 0;
        for (Shell shell : SHELLS.values()) {
            if (shell.center.distanceToSqr(camera.getPosition()) > 16384.0) {
                continue;
            }
            float age = shell.burst < 0.0 ? -1.0F : (float) (now - shell.burst);
            float radius = shell.radius * (age < 0.0F ? 1.0F : expansion(age));
            float appear = Math.max(0.0F, Math.min(1.0F, (float) (now - shell.start) / 2.0F));
            float alpha = appear * (age < 0.0F ? 1.0F : (float) Math.pow(Math.max(0.0F, 1.0F - age / BURST_TICKS), 1.5));
            shell.colours(appear, alpha, age);
            shell.cell = PixelFx.gridFor(radius);
            shell.first = cells;
            PixelFx.discBands(radius, BANDS, shell.cell, ExecutionBurstBubble::keep);
            shell.last = cells;
            DRAWN.add(shell);
        }
        if (DRAWN.isEmpty() || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        PoseStack stack = event.getPoseStack();
        var shared = mc.renderBuffers().bufferSource();
        var buffers = WorldRenderBuffers.ordered(shared);
        // With Iris alone the rim draws immediately, so a queued fill would cover it at the late composite.
        RenderType fill = buffers != shared && !ShaderPacks.inUse()
                ? RenderType.entityTranslucentEmissive(WHITE, false) : TuskRenderTypes.flat();
        draw(stack, camera, buffers, fill, true);
        draw(stack, camera, buffers, TuskRenderTypes.glow(), false);
    }

    private static void keep(float x, float y, int band) {
        if (cells == cellX.length) {
            cellX = Arrays.copyOf(cellX, cells * 2);
            cellY = Arrays.copyOf(cellY, cells * 2);
            cellBand = Arrays.copyOf(cellBand, cells * 2);
        }
        cellX[cells] = x;
        cellY[cells] = y;
        cellBand[cells] = band;
        cells++;
    }

    private static void follow(TuskEntity stand, float partial, double now, Set<UUID> active) {
        boolean breach = stand.isBreachExecution();
        float cue = breach
                ? ExecutionCombatTiming.cueTicks(stand.getExecutionCombatStage(), stand.getNailAnimationTicks(partial), true)
                : stand.getExecutionVisualCue(partial);
        float start = ExecutionCombatTiming.bubbleStart(breach);
        float burst = ExecutionCombatTiming.bubbleBurst(breach);
        LivingEntity victim = ExecutionTargets.victim(stand);
        if (cue < start || cue > burst + BURST_TICKS || victim == null) {
            return;
        }
        active.add(stand.getUUID());
        Vec3 p = victim.getPosition(ClientUtil.partialTick(victim)).add(0.0, victim.getBbHeight() * 0.5, 0.0);
        float size = initialRadius(victim.getBbHeight(), victim.getBbWidth());
        Shell shell = SHELLS.computeIfAbsent(stand.getUUID(), id -> new Shell(p, size, now - (cue - start)));
        if (shell.burst < 0.0) {
            shell.center = p;
            if (cue >= burst) {
                shell.burst = now - (cue - burst);
            }
        }
    }

    /** Every drawn shell's fill (or rim) in one batch: the sixteen bands' cells from the frame's one grid walk. */
    private static void draw(PoseStack stack, Camera camera, MultiBufferSource.BufferSource buffers, RenderType type,
            boolean fill) {
        VertexConsumer out = buffers.getBuffer(type);
        for (Shell shell : DRAWN) {
            Vec3 at = shell.center.subtract(camera.getPosition());
            stack.pushPose();
            // The firework flash writes depth at this center. Apply vanilla's view offset about the eye
            // so both layers sit in front of the flash without shifting their projected outline.
            if (shell.burst >= 0.0) {
                stack.scale(FLASH_VIEW_SCALE, FLASH_VIEW_SCALE, FLASH_VIEW_SCALE);
            }
            stack.translate(at.x, at.y, at.z);
            stack.mulPose(camera.rotation());
            Matrix4f pose = stack.last().pose();
            int[] colours = fill ? shell.fill : shell.rim;
            for (int i = shell.first; i < shell.last; i++) {
                int argb = colours[cellBand[i]];
                if (FastColor.ARGB32.alpha(argb) != 0) {
                    PixelFx.cellQuad(pose, out, ORIGIN, X, Y, cellX[i], cellY[i], shell.cell, argb);
                }
            }
            stack.popPose();
        }
        buffers.endBatch(type);
    }

    private static final Vector3f X = new Vector3f(1.0F, 0.0F, 0.0F);
    private static final Vector3f Y = new Vector3f(0.0F, 1.0F, 0.0F);

    private static final class Shell {
        Vec3 center;
        final float radius;
        final double start;
        double burst = -1.0;
        final int[] fill = new int[BANDS];
        final int[] rim = new int[BANDS];
        float cell;
        int first;
        int last;

        void colours(float appear, float alpha, float age) {
            for (int band = 0; band < BANDS; band++) {
                float radial = (band + 0.5F) / BANDS;
                fill[band] = PixelFx.color(color(radial), interior(radial) * burstOpacity(age) * appear);
                rim[band] = PixelFx.color(color(radial), opacity(radial) * (1.0F - 0.95F * interior(radial)) * alpha);
            }
        }

        Shell(Vec3 center, float radius, double start) {
            this.center = center;
            this.radius = radius;
            this.start = start;
        }
    }
}
