package rotp.addons.ger.client;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.rendertype.ModRenderTypes;

/**
 * Draws the golden curtain ({@link GerRtzCurtain}) on the border of the square of a running Return to Zero, for its user alone: only
 * their own client knows of it. From outside the border nothing is drawn.
 *
 * <p>It lies over the finished picture, after a shader pack's last pass too: light, and a little less green and blue behind it. It is
 * soft where the core's copy of the scene's depth says the ground or a tree meets it. While that copy or the program is missing, a film
 * of vertices takes its place in the level; the frame before tells which of the two is drawn, so there are never both. Render thread.</p>
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, value = Dist.CLIENT)
final class GerRtzCurtainRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float FADES_IN_TICKS = 8;
    private static final float TICKS_PER_SECOND = 20;
    private static final float NANOS_PER_SECOND = 1.0E9F;
    private static final float TOP_BLOCKS = 96;
    private static final int CORNERS_OF_SIDES = GerRtzCurtain.SIDES * 6;

    /** Blocks over the foot. */
    private static final float[] FILM_ROWS = {0, 0.4F, 0.8F, 1.2F, 1.6F, 2.4F, 3.2F, 4.5F, 6, 9, 12, 16, 21, 27, 34, 43};
    private static final int FILM_COLUMN_BLOCKS = 4;
    private static final int FILM_FINE_WITHIN_BLOCKS = 48;

    /** @param ageTicks since the skill was lit */
    private record Lit(ChunkPos center, float ageTicks) {}

    private static @Nullable PostFxProgram program;
    private static int emptyVertexArray;
    private static @Nullable Lit lit;
    private static @Nullable Place place;
    private static boolean overPicture;
    /** Whether the last frame had a depth that fits the picture. */
    private static boolean depthThere = true;

    private GerRtzCurtainRenderer() {}

    /** The player's own Return to Zero, as the server has told this client; null while none runs, and outside its level. */
    @Nullable
    private static Lit lit(ClientLevel level, LocalPlayer player, float partialTick) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        ChunkPos center = state.returnToZeroCenter();
        if (center == null || level.dimension() != state.returnToZeroLevel()) {
            return null;
        }
        long began = state.returnToZeroEndsAt() - GerReturnToZeroAbility.DURATION_TICKS;
        return new Lit(center, level.getGameTime() - began + partialTick);
    }

    // ---------------------------------------------------------------------------------------------- events
    @SubscribeEvent
    static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) GerRtzCurtainRenderer::build);
    }

    private static void build(ResourceManager resources) {
        try {
            PostFxGl.saving(() -> {
                if (program != null) {
                    program.delete();
                    program = null;
                }
                if (emptyVertexArray == 0) {
                    emptyVertexArray = glGenVertexArrays();
                }
                program = PostFxProgram.build("rtz_curtain", "rtz_curtain.vsh", "rtz_curtain.fsh", List.of(),
                        PostFxProgram.resources(resources, GoldExperienceRequiemAddon.MOD_ID, "program"));
            });
        } catch (RuntimeException | LinkageError failure) {
            fail("building its program", failure);
        }
    }

    private static void fail(String what, Throwable failure) {
        LOGGER.warn("Return to Zero's curtain: {} failed; a plain film stands in until the next resource reload.", what, failure);
        program = null;
    }

    @SubscribeEvent
    static void onFrameStart(RenderFrameEvent.Pre event) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        LocalPlayer player = client.player;
        lit = level == null || player == null ? null
                : lit(level, player, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (lit == null) {
            place = null;
            depthThere = true;
            return;
        }
        if (place == null || place.level != level || !place.center.equals(lit.center)) {
            place = new Place(level, lit.center);
        }
        place.follow(player, client.gameRenderer.getMainCamera().getPosition());
        overPicture = program != null && depthThere;
        if (program != null) {
            SceneDepth.request();
        }
    }

    /** Before what paints over the whole picture: the curtain hangs in the world that is painted over. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onRenderStage(RenderLevelStageEvent event) {
        if (lit == null || place == null || GerRtzPackAccess.inShadowPass()) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            if (!overPicture) {
                drawFilm(event.getPoseStack().last(), event.getCamera().getPosition());
            }
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            var main = Minecraft.getInstance().getMainRenderTarget();
            depthThere = SceneDepth.depthB() != 0 && SceneDepth.width() == main.width && SceneDepth.height() == main.height
                    && !CosmosRenderExtent.unavailable();
            if (overPicture && depthThere) {
                drawOverPicture(event.getCamera().getPosition(), new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()));
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- drawing
    /** 0 to 1; nothing outside. */
    private static float shown(Vec3 camera) {
        double inside = Math.min(Math.min(camera.x - place.minX, place.minX + GerRtzCurtain.SIDE_BLOCKS - camera.x),
                Math.min(camera.z - place.minZ, place.minZ + GerRtzCurtain.SIDE_BLOCKS - camera.z));
        return Mth.clamp(lit.ageTicks / FADES_IN_TICKS, 0, 1) * GerRtzCurtain.smooth(0, GerRtzCurtain.EDGE_BLOCKS, (float) inside);
    }

    private static void drawOverPicture(Vec3 camera, Matrix4f viewProjection) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        float shown = shown(camera);
        if (shown <= 0) {
            return;
        }
        float day = place.day();
        float[] foot = place.foot((float) camera.y);
        float lowest = foot[0];
        float highest = foot[0];
        for (float node : foot) {
            lowest = Math.min(lowest, node);
            highest = Math.max(highest, node);
        }
        float bottom = lowest;
        float top = highest + TOP_BLOCKS;
        try {
            PostFxGl.saving(() -> {
                PostFxGl.plain();
                glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
                glViewport(0, 0, main.width, main.height);
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFunc(GL_ONE, GL_SRC1_COLOR);
                glColorMask(true, true, true, false);
                glBindVertexArray(emptyVertexArray);
                program.use();
                program.set("ViewProj", viewProjection)
                        .set("Side", GerRtzCurtain.SIDE_BLOCKS)
                        .set("Corner", (float) (place.minX - camera.x), (float) (place.minZ - camera.z))
                        .set("Bottom", bottom)
                        .set("Top", top)
                        .set("DepthFilled", SceneDepth.extentX(), SceneDepth.extentY())
                        .set("CameraY", (float) camera.y)
                        .set("Seconds", lit.ageTicks / TICKS_PER_SECOND)
                        .set("Light", GerRtzCurtain.light(day))
                        .set("Colour", GerRtzCurtain.colour(0, day), GerRtzCurtain.colour(1, day), GerRtzCurtain.colour(2, day))
                        .set("Takes", GerRtzCurtain.takes(0, day), GerRtzCurtain.takes(1, day), GerRtzCurtain.takes(2, day))
                        .set("Folds", GerRtzCurtain.betweenFolds(day), GerRtzCurtain.onFolds(day))
                        .set("FlatGains", GerRtzCurtain.flatGains(day))
                        .set("Day", day)
                        .set("Shown", shown)
                        .setVec4Array("Foot", foot, foot.length / 4)
                        .sampler("Depth", 0, GL_TEXTURE_2D, SceneDepth.depthB());
                glDrawArrays(GL_TRIANGLES, 0, CORNERS_OF_SIDES);
                // NVIDIA's plain query still tells the last mask set for all buffers after each has got its own back
                glColorMask(true, true, true, true);
            });
        } catch (RuntimeException | LinkageError failure) {
            fail("drawing", failure);
        }
    }

    /** The same veil in two layers: what the haze leaves of the level, and the light on it. */
    private static void drawFilm(PoseStack.Pose pose, Vec3 camera) {
        float shown = shown(camera);
        if (shown <= 0) {
            return;
        }
        float[] foot = place.foot((float) camera.y);
        List<List<FilmColumn>> sides = new ArrayList<>();
        for (int side = 0; side < GerRtzCurtain.SIDES; side++) {
            List<FilmColumn> columns = new ArrayList<>();
            for (float along = 0; along <= GerRtzCurtain.SIDE_BLOCKS;) {
                FilmColumn column = new FilmColumn(side, along, camera, foot, shown);
                columns.add(column);
                // Farther off the folds are not seen.
                boolean near = Mth.length(column.x, column.z) < FILM_FINE_WITHIN_BLOCKS + FILM_COLUMN_BLOCKS;
                along = near ? along + 1 : (Mth.floor(along) / FILM_COLUMN_BLOCKS + 1) * FILM_COLUMN_BLOCKS;
            }
            sides.add(columns);
        }
        // A pack writes more than colours here, which must not be multiplied.
        if (!ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
            drawLayer(GerRtzRenderTypes.curtainHaze(), sides, column -> column.left, pose);
        }
        drawLayer(ModRenderTypes.standGlow(GerRtzRenderTypes.curtainFilm(), false, false), sides, column -> column.light, pose);
    }

    private static void drawLayer(RenderType type, List<List<FilmColumn>> sides, Function<FilmColumn, int[]> argb, PoseStack.Pose pose) {
        var buffers = WorldRenderBuffers.ordered(Minecraft.getInstance().renderBuffers().bufferSource());
        VertexConsumer vertices = buffers.getBuffer(type);
        for (List<FilmColumn> columns : sides) {
            for (int i = 1; i < columns.size(); i++) {
                FilmColumn from = columns.get(i - 1);
                FilmColumn to = columns.get(i);
                for (int row = 1; row < FILM_ROWS.length; row++) {
                    from.corner(vertices, pose, row - 1, argb.apply(from));
                    to.corner(vertices, pose, row - 1, argb.apply(to));
                    to.corner(vertices, pose, row, argb.apply(to));
                    from.corner(vertices, pose, row, argb.apply(from));
                }
            }
        }
        buffers.endBatch(type);
    }

    /** The film's corners over one place of the border, from the camera. */
    private static final class FilmColumn {
        /** All light a corner can have, for the colour; its opacity is a share of that, so that 256 steps are fine enough. */
        private static final float MOST_LIGHT = 0.45F;
        final float x;
        final float z;
        private final float foot;
        final int[] light = new int[FILM_ROWS.length];
        final int[] left = new int[FILM_ROWS.length];

        FilmColumn(int side, float along, Vec3 camera, float[] nodes, float shown) {
            float day = place.day();
            this.x = (float) (place.minX + GerRtzCurtain.x(side, along) - camera.x);
            this.z = (float) (place.minZ + GerRtzCurtain.z(side, along) - camera.z);
            this.foot = GerRtzCurtain.footAt(nodes, side * GerRtzCurtain.SIDE_BLOCKS + along);
            for (int row = 0; row < FILM_ROWS.length; row++) {
                float y = foot + FILM_ROWS[row];
                float share = shown * GerRtzCurtain.film(side, along, (float) (y + camera.y), FILM_ROWS[row], x, y, z,
                        lit.ageTicks / TICKS_PER_SECOND, day);
                int colour = 0;
                int stays = 255;
                for (int channel = 0; channel < 3; channel++) {
                    colour = colour << 8 | Math.round(255 * MOST_LIGHT * GerRtzCurtain.colour(channel, day, share));
                    stays = stays << 8 | Mth.clamp(Math.round(255 * (1 - GerRtzCurtain.takes(channel, day) * GerRtzCurtain.covers(share, day))), 0, 255);
                }
                light[row] = Mth.clamp(Math.round(255 * GerRtzCurtain.light(day) * share / MOST_LIGHT), 0, 255) << 24 | colour;
                left[row] = stays;
            }
        }

        void corner(VertexConsumer vertices, PoseStack.Pose pose, int row, int[] argb) {
            vertices.addVertex(pose, x, foot + FILM_ROWS[row], z).setColor(argb[row]);
        }
    }

    // ---------------------------------------------------------------------------------------------- the place
    /**
     * What the curtain takes from the world round it: the ground along the border, or the user's feet where they have no sky over them, and
     * how bright it is at the camera. All of it glides, so that a step into a cave or a chunk that arrives is not seen as a jump.
     */
    private static final class Place {
        private static final float GLIDE_SECONDS = 1;
        private static final float FEET_BLOCKS_PER_SECOND = 1.2F;
        private static final float FEET_JUMP_BLOCKS = 16;
        private static final long MEASURE_NANOS = 1_000_000_000L;
        /** Sky light below this counts as under the ground the more the less it is. */
        private static final float OPEN_SKY_LIGHT = 4;
        private static final float FULL_LIGHT = 15;
        private static final float TORCH_SHARE = 0.30F;
        /** Beside each node: of these heights the second lowest, so that neither a pit nor a wall is the ground. */
        private static final int[] BESIDE_NODE_BLOCKS = {-6, -3, 0, 3, 6};
        private static final int SMOOTHINGS = 2;

        final ClientLevel level;
        final ChunkPos center;
        final int minX;
        final int minZ;
        float brightness;
        private final float[] ground = new float[GerRtzCurtain.FOOT_NODES];
        private float[] measured = ground;
        private float feet;
        /** 1 under the ground, 0 under the sky. */
        private float buried;
        private boolean settled;
        private long lastNanos;
        private long measuredNanos;

        Place(ClientLevel level, ChunkPos center) {
            this.level = level;
            this.center = center;
            this.minX = SectionPos.sectionToBlockCoord(center.x - GerReturnToZeroAbility.CHUNK_RADIUS);
            this.minZ = SectionPos.sectionToBlockCoord(center.z - GerReturnToZeroAbility.CHUNK_RADIUS);
        }

        void follow(LocalPlayer player, Vec3 camera) {
            long now = System.nanoTime();
            float seconds = (now - lastNanos) / NANOS_PER_SECOND;
            lastNanos = now;
            BlockPos at = BlockPos.containing(camera);
            float sky = level.getBrightness(LightLayer.SKY, at);
            float torch = level.getBrightness(LightLayer.BLOCK, at) / FULL_LIGHT;
            float day = (level.getSkyDarken(1) - 0.2F) / 0.8F;
            float bright = Math.max(day * sky / FULL_LIGHT, TORCH_SHARE * torch * torch);
            float under = 1 - GerRtzCurtain.smooth(0, OPEN_SKY_LIGHT, sky);

            if (!settled || now - measuredNanos >= MEASURE_NANOS) {
                measured = measure((float) player.getY());
                measuredNanos = now;
            }
            float glide = settled ? 1 - (float) Math.exp(-seconds / GLIDE_SECONDS) : 1;
            brightness = Mth.lerp(glide, brightness, bright);
            buried = Mth.lerp(glide, buried, under);
            for (int node = 0; node < ground.length; node++) {
                ground[node] = Mth.lerp(glide, ground[node], measured[node]);
            }

            float away = (float) player.getY() - feet;
            if (!settled || under == 0 || Math.abs(away) > FEET_JUMP_BLOCKS) {
                feet += away;
            } else if (player.onGround()) {
                feet += Mth.clamp(away, -FEET_BLOCKS_PER_SECOND * seconds, FEET_BLOCKS_PER_SECOND * seconds);
            }
            settled = true;
        }

        /** 0 by night, 1 by full daylight. */
        float day() {
            return GerRtzCurtain.smooth(0, 1, brightness);
        }

        /** The foot of the curtain at each node, from the camera. */
        float[] foot(float cameraY) {
            float[] foot = new float[ground.length];
            for (int node = 0; node < foot.length; node++) {
                foot[node] = Mth.lerp(buried, ground[node], feet) - cameraY;
            }
            return foot;
        }

        private int ground(LevelChunk chunk, int x, int z) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            return GerRtzCurtain.ground(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), level.getMinBuildHeight(),
                    y -> {
                        BlockState state = chunk.getBlockState(at.set(x, y, z));
                        return Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(state) && !state.is(BlockTags.LOGS);
                    },
                    y -> level.getBrightness(LightLayer.SKY, at.set(x, y, z)) >= OPEN_SKY_LIGHT);
        }

        /** @param unknown for a chunk this client has not got */
        private float[] measure(float unknown) {
            float[] heights = new float[ground.length];
            float[] beside = new float[BESIDE_NODE_BLOCKS.length];
            for (int node = 0; node < heights.length; node++) {
                int known = 0;
                for (int offset : BESIDE_NODE_BLOCKS) {
                    int border = Math.floorMod(node * GerRtzCurtain.FOOT_NODE_BLOCKS + offset, GerRtzCurtain.BORDER_BLOCKS);
                    int side = border / GerRtzCurtain.SIDE_BLOCKS;
                    float along = border % GerRtzCurtain.SIDE_BLOCKS + 0.5F;
                    int x = Mth.floor(minX + GerRtzCurtain.x(side, along) + 0.5F * GerRtzCurtain.inwardX(side));
                    int z = Mth.floor(minZ + GerRtzCurtain.z(side, along) + 0.5F * GerRtzCurtain.inwardZ(side));
                    LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
                    if (chunk != null) {
                        beside[known++] = ground(chunk, x, z);
                    }
                }
                Arrays.sort(beside, 0, known);
                heights[node] = known == 0 ? unknown : beside[Math.min(1, known - 1)];
            }
            for (int i = 0; i < SMOOTHINGS; i++) {
                float[] rough = heights;
                heights = new float[rough.length];
                for (int node = 0; node < heights.length; node++) {
                    heights[node] = 0.25F * rough[Math.floorMod(node - 1, rough.length)] + 0.5F * rough[node]
                            + 0.25F * rough[(node + 1) % rough.length];
                }
            }
            return heights;
        }
    }
}
