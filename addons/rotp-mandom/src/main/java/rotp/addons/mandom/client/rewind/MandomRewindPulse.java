package rotp.addons.mandom.client.rewind;

import java.io.IOException;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.presentation.RewindPalette;
import rotp.addons.mandom.presentation.RewindTimeline;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The block-grid pulse sweeping out under the user's feet when he lands (0.6 s, muted skin tint): one quad on the
 * top of each block column near the landing. The module's own shader (shaders/core/rewind_pulse) draws the 1/16
 * block seams and the passing front per pixel. A shader pack replaces core shaders, so under one (and if the shader
 * failed to load) the same quads are drawn as ordinary translucent entity geometry with a cell texture, lit per cell
 * from {@link RewindTimeline#pulseCell}.
 *
 * <p>Geometry, not a post pass: Fabulous graphics clear the main depth before the after-level stage, and the quads
 * need no new full-screen route.
 */
final class MandomRewindPulse {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SHADER = MandomAddon.id("rewind_pulse");
    private static final ResourceLocation CELL_TEXTURE = MandomAddon.id("textures/misc/rewind_pulse_cell.png");
    /** Just above the block top; polygon offset does the rest. */
    private static final float LIFT = 0.0125F;
    private static final float MAX_STEP_UP = 1.25F;
    private static final int SCAN_DOWN = 4;
    private static final float FALLBACK_ALPHA = 0.6F;

    private static ShaderInstance shader;

    private static final RenderType SHADED = RenderType.create(
            "rotp_mandom:rewind_pulse",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            1536,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
                    .createCompositeState(false));
    private static final RenderType FALLBACK = RenderType.entityTranslucent(CELL_TEXTURE);

    private static final BlockPos.MutableBlockPos SCAN = new BlockPos.MutableBlockPos();

    private MandomRewindPulse() {}

    static void registerShader(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(
                    new ShaderInstance(event.getResourceProvider(), SHADER, DefaultVertexFormat.POSITION_TEX_COLOR),
                    loaded -> shader = loaded);
        }
        catch (IOException | RuntimeException exception) {
            LOGGER.error("Unable to load the Mandom rewind pulse shader; the pulse uses plain cells.", exception);
        }
    }

    static boolean shaderReady() {
        return shader != null;
    }

    /** Ground height of each column around the landing, relative to the landing's feet. */
    static void scan(BlockGetter level, RewindEcho echo) {
        double feet = echo.landingY;
        int top = (int) Math.floor(feet + MAX_STEP_UP);
        float centreX = (float) (echo.landingX - echo.baseX);
        float centreZ = (float) (echo.landingZ - echo.baseZ);
        float reach = RewindTimeline.PULSE_RADIUS + 0.5F;
        for (int dz = -RewindEcho.RADIUS; dz <= RewindEcho.RADIUS; dz++) {
            for (int dx = -RewindEcho.RADIUS; dx <= RewindEcho.RADIUS; dx++) {
                int index = (dz + RewindEcho.RADIUS) * RewindEcho.GRID + dx + RewindEcho.RADIUS;
                float ox = dx + 0.5F - centreX;
                float oz = dz + 0.5F - centreZ;
                echo.heights[index] = ox * ox + oz * oz > reach * reach
                        ? Float.NaN
                        : surface(level, echo.baseX + dx, echo.baseZ + dz, top, feet);
            }
        }
    }

    private static float surface(BlockGetter level, int x, int z, int top, double feet) {
        boolean covered = blocksBelow(level, x, top + 1, z);
        for (int y = top; y >= top - SCAN_DOWN; y--) {
            BlockState state = level.getBlockState(SCAN.set(x, y, z));
            VoxelShape shape = state.getCollisionShape(level, SCAN);
            if (shape.isEmpty()) {
                covered = false;
                continue;
            }
            double surface = y + shape.max(Direction.Axis.Y);
            if (!covered && surface <= feet + MAX_STEP_UP) {
                return (float) (surface - feet);
            }
            covered = shape.min(Direction.Axis.Y) <= 1.0E-4D;
        }
        return Float.NaN;
    }

    private static boolean blocksBelow(BlockGetter level, int x, int y, int z) {
        BlockState state = level.getBlockState(SCAN.set(x, y, z));
        VoxelShape shape = state.getCollisionShape(level, SCAN);
        return !shape.isEmpty() && shape.min(Direction.Axis.Y) <= 1.0E-4D;
    }

    static void render(
            RewindEcho echo, float age, PoseStack.Pose pose,
            double cameraX, double cameraY, double cameraZ, MultiBufferSource.BufferSource buffers) {
        float fade = RewindTimeline.pulseFade(age);
        if (fade <= 0.0F) {
            return;
        }
        float front = RewindTimeline.pulseFront(age);
        int rgb = RewindPalette.pulse(echo.route);
        int red = rgb >> 16 & 0xFF;
        int green = rgb >> 8 & 0xFF;
        int blue = rgb & 0xFF;
        float originX = (float) (echo.baseX - cameraX);
        float originY = (float) (echo.landingY - cameraY) + LIFT;
        float originZ = (float) (echo.baseZ - cameraZ);
        float centreX = (float) (echo.landingX - echo.baseX);
        float centreZ = (float) (echo.landingZ - echo.baseZ);
        ShaderInstance current = shader;
        if (current != null && !echo.shaderPack) {
            VertexConsumer consumer = buffers.getBuffer(SHADED);
            for (int dz = -RewindEcho.RADIUS; dz <= RewindEcho.RADIUS; dz++) {
                for (int dx = -RewindEcho.RADIUS; dx <= RewindEcho.RADIUS; dx++) {
                    float height = echo.heights[(dz + RewindEcho.RADIUS) * RewindEcho.GRID + dx + RewindEcho.RADIUS];
                    if (Float.isNaN(height)) {
                        continue;
                    }
                    float x0 = originX + dx;
                    float z0 = originZ + dz;
                    float y = originY + height;
                    consumer.addVertex(pose, x0, y, z0).setUv(dx, dz).setColor(red, green, blue, 255);
                    consumer.addVertex(pose, x0, y, z0 + 1.0F).setUv(dx, dz + 1.0F).setColor(red, green, blue, 255);
                    consumer.addVertex(pose, x0 + 1.0F, y, z0 + 1.0F).setUv(dx + 1.0F, dz + 1.0F)
                            .setColor(red, green, blue, 255);
                    consumer.addVertex(pose, x0 + 1.0F, y, z0).setUv(dx + 1.0F, dz).setColor(red, green, blue, 255);
                }
            }
            current.safeGetUniform("RewindWave").set(
                    front, RewindTimeline.PULSE_BAND, fade, RewindTimeline.PULSE_RADIUS + 0.5F);
            current.safeGetUniform("RewindCenter").set(centreX, centreZ);
            buffers.endBatch(SHADED);
            return;
        }
        VertexConsumer consumer = buffers.getBuffer(FALLBACK);
        for (int dz = -RewindEcho.RADIUS; dz <= RewindEcho.RADIUS; dz++) {
            for (int dx = -RewindEcho.RADIUS; dx <= RewindEcho.RADIUS; dx++) {
                float height = echo.heights[(dz + RewindEcho.RADIUS) * RewindEcho.GRID + dx + RewindEcho.RADIUS];
                if (Float.isNaN(height)) {
                    continue;
                }
                float ox = dx + 0.5F - centreX;
                float oz = dz + 0.5F - centreZ;
                float light = RewindTimeline.pulseCell((float) Math.sqrt(ox * ox + oz * oz), front) * fade;
                int alpha = (int) (light * FALLBACK_ALPHA * 255.0F);
                if (alpha < 26) {
                    continue;
                }
                int color = alpha << 24 | rgb;
                float x0 = originX + dx;
                float z0 = originZ + dz;
                float y = originY + height;
                cellVertex(consumer, pose, x0, y, z0, color, 0.0F, 0.0F);
                cellVertex(consumer, pose, x0, y, z0 + 1.0F, color, 0.0F, 1.0F);
                cellVertex(consumer, pose, x0 + 1.0F, y, z0 + 1.0F, color, 1.0F, 1.0F);
                cellVertex(consumer, pose, x0 + 1.0F, y, z0, color, 1.0F, 0.0F);
            }
        }
        buffers.endBatch(FALLBACK);
    }

    private static void cellVertex(
            VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, int color, float u, float v) {
        consumer.addVertex(pose, x, y, z)
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}
