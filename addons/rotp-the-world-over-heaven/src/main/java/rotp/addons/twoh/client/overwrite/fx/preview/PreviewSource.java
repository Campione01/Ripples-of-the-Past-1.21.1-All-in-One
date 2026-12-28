package rotp.addons.twoh.client.overwrite.fx.preview;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;
import rotp.addons.twoh.overwrite.area.AreaChanges;

/**
 * Everything {@link PreviewMesher} needs of the level and its renderers, taken in one go on the render thread.
 *
 * @param now    the blocks as they are
 * @param then   the blocks as they would be
 * @param shapes by the states that only a block entity's renderer draws, such as chests: what it draws of them, as at rest
 * @param atlas  the texture of all block models
 */
record PreviewSource(AreaChanges changes, PreviewView now, PreviewView then, Map<BlockState, List<ShapeQuad>> shapes, int atlas) {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Blocks whose renderer has failed, so that each is told of once. */
    private static final Set<Block> UNDRAWN = ConcurrentHashMap.newKeySet();

    /** One face in the coordinates of its block, four of everything; its shade is in the colour. */
    record ShapeQuad(int texture, float[] x, float[] y, float[] z, float[] u, float[] v, int[] colour) {}

    /**
     * What has to be asked of the level for these changes; any thread.
     *
     * @param sections  those the changes and their neighbours lie in
     * @param drawn     the states that have no model but a block entity, each with one place where it is or would be
     * @param modelled  where a block entity could tell its model what to look like
     */
    record Wants(AreaChanges changes, LongSet sections, Map<BlockState, BlockPos> drawn, LongList modelled) {
        static Wants read(byte[] told) {
            var changes = AreaChanges.read(told);
            var sections = new LongOpenHashSet();
            var drawn = new HashMap<BlockState, BlockPos>();
            var modelled = new LongArrayList();
            changes.visit((x, y, z, pair) -> {
                for (int corner = 0; corner < 8; corner++) {
                    sections.add(SectionPos.asLong(SectionPos.blockToSectionCoord(x + ((corner & 1) == 0 ? -1 : 1)),
                            SectionPos.blockToSectionCoord(y + ((corner & 2) == 0 ? -1 : 1)),
                            SectionPos.blockToSectionCoord(z + ((corner & 4) == 0 ? -1 : 1))));
                }
                if (pair.now().hasBlockEntity()) {
                    if (hasModel(pair.now())) modelled.add(BlockPos.asLong(x, y, z));
                    else drawn.computeIfAbsent(pair.now(), state -> new BlockPos(x, y, z));
                }
                if (pair.then().hasBlockEntity() && !hasModel(pair.then())) {
                    drawn.computeIfAbsent(pair.then(), state -> new BlockPos(x, y, z));
                }
            });
            return new Wants(changes, sections, drawn, modelled);
        }
    }

    static boolean hasModel(BlockState state) {
        return state.getRenderShape() == RenderShape.MODEL;
    }

    static PreviewSource take(ClientLevel level, Wants wants) {
        var sections = new Long2ObjectOpenHashMap<PalettedContainer<BlockState>>();
        wants.sections().forEach(key -> {
            var chunk = level.getChunkSource().getChunk(SectionPos.x(key), SectionPos.z(key), ChunkStatus.FULL, false);
            if (chunk == null) return;
            int index = chunk.getSectionIndexFromSectionY(SectionPos.y(key));
            if (index < 0 || index >= chunk.getSectionsCount() || chunk.getSection(index).hasOnlyAir()) return;
            sections.put(key, chunk.getSection(index).getStates().copy());
        });
        var modelData = new Long2ObjectOpenHashMap<ModelData>();
        wants.modelled().forEach(key -> {
            var data = level.getModelData(BlockPos.of(key));
            if (data != ModelData.EMPTY) modelData.put(key, data);
        });
        var shapes = new HashMap<BlockState, List<ShapeQuad>>();
        wants.drawn().forEach((state, pos) -> shapes.put(state, draw(level, state, pos)));
        int atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId();
        return new PreviewSource(wants.changes(), view(level, sections, modelData, null), view(level, sections, modelData, wants.changes()),
                shapes, atlas);
    }

    private static PreviewView view(ClientLevel level, Long2ObjectMap<PalettedContainer<BlockState>> sections,
            Long2ObjectMap<ModelData> modelData, @Nullable AreaChanges changes) {
        return new PreviewView(level, sections, modelData, changes);
    }

    /** What the block entity's own renderer makes of a new one in this state: closed, blank, at rest. */
    private static List<ShapeQuad> draw(ClientLevel level, BlockState state, BlockPos pos) {
        try {
            if (!(state.getBlock() instanceof EntityBlock block)) return List.of();
            var entity = block.newBlockEntity(pos, state);
            if (entity == null) return List.of();
            entity.setLevel(level);
            BlockEntityRenderer<BlockEntity> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
            if (renderer == null) return List.of();
            var quads = new ArrayList<ShapeQuad>();
            var layers = new LinkedHashMap<RenderType, QuadRecorder>();
            renderer.render(entity, 0, new PoseStack(), type -> layers.computeIfAbsent(type, layer -> recorder(level, layer, quads)),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            layers.values().forEach(QuadRecorder::end);
            return quads;
        } catch (RuntimeException | LinkageError failure) {
            if (UNDRAWN.add(state.getBlock())) {
                LOGGER.warn("Preview of a noted place: {} cannot be drawn and is left out", state, failure);
            }
            return List.of();
        }
    }

    private static QuadRecorder recorder(ClientLevel level, RenderType type, List<ShapeQuad> quads) {
        if (type.mode() != VertexFormat.Mode.QUADS || !type.format().contains(VertexFormatElement.UV0)) return new QuadRecorder(quad -> {});
        type.setupRenderState();
        int texture = RenderSystem.getShaderTexture(0);
        type.clearRenderState();
        return new QuadRecorder(quad -> {
            var normal = normal(quad, new Vector3f());
            float shade = level.getShade(normal.x, normal.y, normal.z, true);
            var colour = quad.colour.clone();
            for (int corner = 0; corner < colour.length; corner++) colour[corner] = shaded(colour[corner], shade);
            quads.add(new ShapeQuad(texture, quad.x.clone(), quad.y.clone(), quad.z.clone(), quad.u.clone(), quad.v.clone(), colour));
        });
    }

    /** Which way a face looks, by its corners. */
    static Vector3f normal(QuadRecorder quad, Vector3f into) {
        float ax = quad.x[2] - quad.x[0];
        float ay = quad.y[2] - quad.y[0];
        float az = quad.z[2] - quad.z[0];
        float bx = quad.x[3] - quad.x[1];
        float by = quad.y[3] - quad.y[1];
        float bz = quad.z[3] - quad.z[1];
        into.set(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx);
        float length = into.length();
        return length > 0 ? into.div(length) : into.set(0, 1, 0);
    }

    /** @param colour red in the lowest byte, as {@link QuadRecorder#colour} */
    static int shaded(int colour, float shade) {
        int red = (int) ((colour & 0xFF) * shade);
        int green = (int) ((colour >> 8 & 0xFF) * shade);
        int blue = (int) ((colour >> 16 & 0xFF) * shade);
        return red | green << 8 | blue << 16 | colour & 0xFF000000;
    }
}
