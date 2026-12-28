package rotp.addons.chocolatedisco.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import rotp.addons.chocolatedisco.DiscoGrid;
import rotp.addons.chocolatedisco.DiscoView;
import rotp.core.client.ClientGlobals;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.init.ModStatusEffects;

/** Chocolate Disco's projection follows the same cells and surface heights used for targeting. */
public final class DiscoGridRenderer {
    private static final int GOLD = 0xE5C65A;
    private static final int CYAN = 0x5A96B8;
    private static final int CORAL = 0xD8686E;
    private static final int FLASH_TICKS = 7;
    private static final float SURFACE_LIFT = 0.03F;
    private static final Map<BoardSize, Labels> LABELS = new HashMap<>();
    private static final float RULER_OFFSET = 0.82F;
    // The rulers in the board's gold, the selected cell and its row and column in white; each label has a dark outline,
    // as vanilla's glowing sign text does, so it reads on grass, sand and stone alike.
    private static final int RULER_TEXT = 0xFFEBD278;
    private static final int SELECTED_TEXT = 0xFFFFFFFF;
    private static final int RULER_OUTLINE = 0xC0281C0E;
    private static final int SELECTED_OUTLINE = 0xFF281C0E;

    private DiscoGridRenderer() {}

    public static void register(IEventBus bus) {
        bus.addListener(DiscoGridRenderer::setup);
        NeoForge.EVENT_BUS.addListener(DiscoGridRenderer::render);
    }

    private static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MarkerRenderer.registerMarkerRenderer(new TargetMarker(Minecraft.getInstance())));
    }

    private record BoardSize(int width, int rows) {}

    private record Labels(String[] letters, String[] numbers, String[] coordinates) {
        Labels(BoardSize size) {
            this(new String[size.width], new String[size.rows], new String[size.width * size.rows]);
            for (int col = 0; col < letters.length; col++) letters[col] = GridCoordinate.column(col);
            for (int row = 0; row < numbers.length; row++) numbers[row] = Integer.toString(row + 1);
            for (int cell = 0; cell < coordinates.length; cell++) {
                coordinates[cell] = letters[cell % size.width] + numbers[cell / size.width];
            }
        }
    }

    private static void render(RenderLevelStageEvent event) {
        if (!WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null || !ClientGlobals.canSeeStands) return;
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity user) || !user.isAlive()) continue;
            DiscoGrid grid = DiscoView.grid(user);
            if (grid == null || grid.suppressed() || grid.origin() == null) continue;
            project(event, mc, user, grid, camera, partial);
        }
    }

    private static void project(RenderLevelStageEvent event, Minecraft mc, LivingEntity user, DiscoGrid grid,
            Vec3 camera, float partial) {
        ClientLevel level = mc.level;
        double[] heights = grid.heights();
        int selected = grid.selectedCell();
        boolean anchored = grid.anchored();
        float pulse = 0.75F + 0.25F * Mth.sin((event.getRenderTick() + partial) * 0.35F);
        long flashTime = grid.flashTime();
        float progress = (level.getGameTime() - flashTime + partial) / FLASH_TICKS;
        boolean flashing = flashTime >= 0 && progress >= 0 && progress < 1;
        int from = flashing ? grid.sourceCell() : -1;
        int to = flashing ? grid.flashCell() : -1;
        MultiBufferSource.BufferSource buffers = WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource());
        // Vanilla's sorted position/color quads use depth testing, no depth writes and no back-face culling.
        RenderType layer = RenderType.debugStructureQuads();
        Projection projection = new Projection(event.getPoseStack().last(), buffers.getBuffer(layer));
        BlockPos.MutableBlockPos ground = new BlockPos.MutableBlockPos();
        int width = grid.width();
        BlockPos[] visible = new BlockPos[grid.cells()];
        int wearerCell = -1;
        for (int cell = 0; cell < visible.length; cell++) {
            BlockPos pos = grid.cellPos(cell);
            double surface = heights[cell];
            if (!Double.isFinite(surface) || !level.hasChunkAt(pos)) continue;
            boolean arrival = cell == to;
            boolean capture = cell == from;
            boolean target = cell == selected;
            int height = arrival || capture ? 3 : target ? 2 : 1;
            if (!event.getFrustum().isVisible(new AABB(pos.getX(), surface - 1, pos.getZ(),
                    pos.getX() + 1, surface + height + SURFACE_LIFT, pos.getZ() + 1))) continue;
            visible[cell] = pos;
            float x = (float) (pos.getX() - camera.x);
            float y = (float) (surface - camera.y) + SURFACE_LIFT;
            float z = (float) (pos.getZ() - camera.z);
            boolean source = pos.getX() == user.getBlockX() && pos.getZ() == user.getBlockZ();
            if (source) wearerCell = cell;
            int col = cell % width;
            int row = cell / width;
            boolean axis = selected >= 0 && (col == selected % width || row == selected / width);
            boolean rim = row == 0 || row == grid.rows() - 1 || col == 0 || col == width - 1;
            int border = rim && anchored && !source ? CYAN : GOLD;
            if (target) border = CORAL;
            if (capture) border = CYAN;
            if (arrival) border = CORAL;
            boolean emphasized = arrival || capture || target || source;
            int fill = emphasized ? alpha(border, target ? Math.round(124 * pulse) : 88)
                    : axis ? alpha(GOLD, 55) : (cell & 1) == 0 ? 0x22DCA934 : 0x228C6118;
            ground.set(pos.getX(), Mth.ceil(surface) - 1, pos.getZ());
            VoxelShape shape = level.getBlockState(ground).getCollisionShape(level, ground);
            projection.tile(shape, x, y, z, fill, alpha(border, emphasized ? 255 : rim ? 180 : 125),
                    emphasized ? 1F / 16 : rim ? 1F / 32 : 1F / 64);
            if (arrival || capture) {
                projection.flash(x, y, z, border, progress, arrival);
            }
            else if (target) {
                projection.curtain(x, y, z, 1.5F, alpha(CORAL, Math.round(24 * pulse)));
            }
        }
        buffers.endBatch(layer);
        labels(mc.font, buffers, event.getPoseStack().last(), camera, grid, visible, heights, wearerCell);
    }

    private static int alpha(int rgb, int opacity) {
        return opacity << 24 | rgb;
    }

    private static void labels(Font font, MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Vec3 camera,
            DiscoGrid grid, BlockPos[] visible, double[] heights, int wearerCell) {
        Direction forward = grid.facing();
        Direction right = forward.getClockWise();
        float yaw = (180.0F - forward.toYRot()) * Mth.DEG_TO_RAD;
        Matrix4f matrix = new Matrix4f();
        int selected = grid.selectedCell();
        int width = grid.width();
        Labels labels = LABELS.computeIfAbsent(new BoardSize(width, grid.rows()), Labels::new);
        for (int cell = 0; cell < visible.length; cell++) {
            BlockPos pos = visible[cell];
            if (pos == null) continue;
            int col = cell % width;
            int row = cell / width;
            float x = (float) (pos.getX() + 0.5 - camera.x);
            float y = (float) (heights[cell] - camera.y) + SURFACE_LIFT + 0.01F;
            float z = (float) (pos.getZ() + 0.5 - camera.z);
            if (cell == selected || cell == wearerCell) {
                drawLabel(font, buffers, matrix.set(pose.pose()).translate(x, y, z), yaw,
                        labels.coordinates[cell], cell == selected);
            }
            // Repeat the scales on opposite edges so both axes remain visible from inside the board.
            if (row == 0 || row == grid.rows() - 1) {
                float offset = row == 0 ? -RULER_OFFSET : RULER_OFFSET;
                drawLabel(font, buffers, matrix.set(pose.pose()).translate(x + forward.getStepX() * offset,
                        y, z + forward.getStepZ() * offset), yaw, labels.letters[col],
                        selected >= 0 && col == selected % width);
            }
            if (col == 0 || col == width - 1) {
                float offset = col == 0 ? -RULER_OFFSET : RULER_OFFSET;
                drawLabel(font, buffers, matrix.set(pose.pose()).translate(x + right.getStepX() * offset,
                        y, z + right.getStepZ() * offset), yaw, labels.numbers[row],
                        selected >= 0 && row == selected / width);
            }
        }
        buffers.endLastBatch();
    }

    private static void drawLabel(Font font, MultiBufferSource buffers, Matrix4f matrix, float yaw,
            String label, boolean selected) {
        int width = font.width(label);
        float scale = Math.min(selected ? 0.052F : 0.041F, 0.76F / width);
        matrix.rotateY(yaw).rotateX(Mth.HALF_PI).scale(scale, scale, -scale);
        font.drawInBatch8xOutline(Component.literal(label).getVisualOrderText(), -width * 0.5F,
                -font.lineHeight * 0.5F, selected ? SELECTED_TEXT : RULER_TEXT,
                selected ? SELECTED_OUTLINE : RULER_OUTLINE, matrix, buffers, LightTexture.FULL_BRIGHT);
    }

    private record Projection(PoseStack.Pose pose, VertexConsumer vertices) {
        void tile(VoxelShape shape, float x, float y, float z, int fill, int edge, float width) {
            if (shape.isEmpty() || shape == Shapes.block()) {
                surface(x, y, z, x + 1, z + 1, fill, edge, width);
                return;
            }
            // A stair's two treads share a coordinate but do not share a Y plane.
            float base = y - (float) shape.max(Direction.Axis.Y);
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                    surface(x + (float) x0, base + (float) y1, z + (float) z0,
                            x + (float) x1, z + (float) z1, fill, edge, width));
        }

        private void surface(float x, float y, float z, float right, float far, int fill, int edge, float width) {
            float w = Math.min(width, 0.5F * Math.min(right - x, far - z));
            flat(x + w, y, z + w, right - w, far - w, fill);
            flat(x, y, z, right, z + w, edge);
            flat(x, y, far - w, right, far, edge);
            flat(x, y, z + w, x + w, far - w, edge);
            flat(right - w, y, z + w, right, far - w, edge);
        }

        private void flat(float x, float y, float z, float right, float far, int color) {
            vertices.addVertex(pose, x, y, z).setColor(color);
            vertices.addVertex(pose, x, y, far).setColor(color);
            vertices.addVertex(pose, right, y, far).setColor(color);
            vertices.addVertex(pose, right, y, z).setColor(color);
        }

        void flash(float x, float y, float z, int color, float progress, boolean arrival) {
            float fade = 1 - progress;
            curtain(x, y, z, 3, alpha(color, Math.round(100 * fade)));
            // A narrow band rises at the capture square and falls at the destination.
            float offset = (arrival ? fade : progress) * 2.875F;
            curtain(x, y + offset, z, 0.125F, alpha(color, Math.round(245 * fade)));
        }

        void curtain(float x, float y, float z, float height, int color) {
            float left = x + 1F / 32, right = x + 31F / 32;
            float near = z + 1F / 32, far = z + 31F / 32;
            wall(left, near, right, near, y, height, color);
            wall(right, near, right, far, y, height, color);
            wall(right, far, left, far, y, height, color);
            wall(left, far, left, near, y, height, color);
        }

        private void wall(float x, float z, float x1, float z1, float y, float height, int color) {
            vertices.addVertex(pose, x, y, z).setColor(color);
            vertices.addVertex(pose, x1, y, z1).setColor(color);
            vertices.addVertex(pose, x1, y + height, z1).setColor(color);
            vertices.addVertex(pose, x, y + height, z).setColor(color);
        }
    }

    /** Only the wearer sees the target badge. The server supplies the apparent target, including a decoy. */
    private static final class TargetMarker extends MarkerRenderer {
        TargetMarker(Minecraft mc) {
            super("cs_select_entity", mc);
            renderThroughBlocks = false;
            useStandSkinColor = true;
        }

        @Override
        protected boolean shouldRender() {
            return mc.gameMode != null && mc.level != null && mc.player != null && ClientGlobals.canSeeStands;
        }

        @Override
        protected void renderAt(PoseStack stack, MarkerInstance marker, Camera camera, Vec3 diff,
                float partialTick, StandSkin skin, int color) {
            boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
            if (!blending) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
            }
            try {
                super.renderAt(stack, marker, camera, diff, partialTick, skin, color);
            }
            finally {
                if (!blending) RenderSystem.disableBlend();
            }
        }

        @Override
        protected void updatePositions(List<MarkerInstance> markers, float partialTick) {
            DiscoGrid grid = DiscoView.grid(mc.player);
            if (grid == null || grid.suppressed() || grid.origin() == null || grid.trackedId() < 0) return;
            if (mc.level.getEntity(grid.trackedId()) instanceof LivingEntity target && target.isAlive()
                    && !target.isInvisible() && !target.hasEffect(ModStatusEffects.FULL_INVISIBILITY)
                    && mc.player.hasLineOfSight(target)) {
                markers.add(new MarkerInstance(entityMarkerPos(target, partialTick)));
            }
        }
    }
}
