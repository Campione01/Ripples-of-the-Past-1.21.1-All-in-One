package rotp.addons.twoh.client.overwrite.fx.preview;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;
import rotp.addons.twoh.client.overwrite.fx.preview.PreviewMesh.Part;
import rotp.addons.twoh.client.overwrite.fx.preview.PreviewSource.ShapeQuad;
import rotp.addons.twoh.overwrite.area.AreaChanges.Pair;

/**
 * Builds the faces of a preview with the game's own block and liquid tesselation, off the render thread. What comes back
 * is built in the level as it would be, so it is one body with what stays, open only to the air and to what goes; what
 * goes and what becomes another block is built in the level as it is, so only what can be seen now is touched.
 */
final class PreviewMesher {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 45 MB on the graphics card. What takes more is not shown at all, rather than half of it. */
    private static final int MOST_QUADS = 400_000;
    /** Models may reach out of their block. */
    private static final double REACH_BLOCKS = 1;
    /** Blocks that have failed, so that each is told of once. */
    private static final Set<Block> LEFT_OUT = ConcurrentHashMap.newKeySet();

    private enum Kind { COMES, GOES, BECOMES }

    /** What is seen of a change; null where nothing is. */
    private record Seen(@Nullable Kind model, @Nullable Kind liquid) {}

    /** @param tint the model's number for the colour of this face; negative for none */
    private record Face(TextureAtlasSprite sprite, int tint) {}

    private record PartKey(boolean comes, int texture, long section) {}

    private final PreviewSource source;
    private final BlockPos centre;
    private final BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
    private final Map<Pair, Seen> seen = new HashMap<>();
    private final Map<BlockState, Face[]> faces = new HashMap<>();
    private final Map<PartKey, Part> parts = new HashMap<>();
    private final RandomSource random = RandomSource.create();
    private final QuadRecorder recorder = new QuadRecorder(this::take);
    private final Vector3f normal = new Vector3f();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
    private PoseStack pose = new PoseStack();
    private int quads;
    private PreviewView view;

    // of the block at hand
    private Kind kind = Kind.COMES;
    private boolean isTurf;
    private boolean isClear;
    private int texture;
    /** The block whose faces are laid over the present one's, where the two do not have the same shape. */
    private @Nullable BlockState dress;
    private float fromX;
    private float fromY;
    private float fromZ;
    private @Nullable Part part;
    private int quadsBefore;

    PreviewMesher(PreviewSource source) {
        this.source = source;
        this.centre = source.changes().shape().centre();
        this.view = source.now();
    }

    /** @return null if it is more than can be shown without being felt */
    @Nullable PreviewMesh mesh() {
        build(source.now());
        build(source.then());
        if (quads > MOST_QUADS) {
            LOGGER.debug("Preview of a noted place: {} are more than can be shown", source.changes());
            return null;
        }
        parts.values().forEach(Part::finish);
        return new PreviewMesh(centre, source.atlas(), parts.values().stream()
                .sorted(Comparator.comparing((Part some) -> some.comes).thenComparingInt(some -> some.texture)).toList());
    }

    /** The game keeps the light of a position for the next block beside it, so each view is gone through by itself. */
    private void build(PreviewView view) {
        this.view = view;
        ModelBlockRenderer.enableCaching();
        try {
            source.changes().visit(this::block);
        } finally {
            ModelBlockRenderer.clearCache();
        }
    }

    private void block(int x, int y, int z, Pair pair) {
        if (quads > MOST_QUADS) return;
        var what = seen.computeIfAbsent(pair, this::see);
        if (what.model() == null && what.liquid() == null) return;
        pos.set(x, y, z);
        try {
            if (view == source.then()) {
                if (what.model() == Kind.COMES) model(pair.then(), Kind.COMES);
                if (what.liquid() == Kind.COMES) liquid(pair.then(), Kind.COMES);
            } else {
                if (what.model() == Kind.GOES) model(pair.now(), Kind.GOES);
                if (what.model() == Kind.BECOMES) becomes(pair);
                if (what.liquid() == Kind.GOES) liquid(pair.now(), Kind.GOES);
            }
        } catch (RuntimeException failure) {
            // one block of a mod that cannot be built like this does not cost the others
            recorder.drop();
            pose = new PoseStack();
            dress = null;
            if (LEFT_OUT.add(pair.then().getBlock()) | LEFT_OUT.add(pair.now().getBlock())) {
                LOGGER.warn("Preview of a noted place: {} to {} cannot be built and is left out", pair.now(), pair.then(), failure);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- what is seen
    private Seen see(Pair pair) {
        var now = pair.now();
        var then = pair.then();
        boolean nowShows = shows(now);
        boolean thenShows = shows(then);
        Kind model;
        if (nowShows && thenShows && looksTheSame(now, then)) model = null;
        else if (thenShows && (!nowShows || now.canBeReplaced())) model = Kind.COMES;
        else if (nowShows && (!thenShows || then.canBeReplaced())) model = Kind.GOES;
        else model = nowShows ? Kind.BECOMES : null;

        var liquidNow = now.getFluidState().getType();
        var liquidThen = then.getFluidState().getType();
        Kind liquid = liquidNow.isSame(liquidThen) ? null : liquidThen.isSame(Fluids.EMPTY) ? Kind.GOES : Kind.COMES;
        // the water that a wall stands in is no news beside the wall
        return new Seen(model, model == null || model == liquid ? liquid : null);
    }

    private boolean shows(BlockState state) {
        return PreviewSource.hasModel(state) || !source.shapes().getOrDefault(state, List.of()).isEmpty();
    }

    /** Leaves count how far their trunk is, and nobody sees it. */
    private boolean looksTheSame(BlockState now, BlockState then) {
        return PreviewSource.hasModel(now) && PreviewSource.hasModel(then) && blocks.getBlockModel(now) == blocks.getBlockModel(then);
    }

    // ---------------------------------------------------------------------------------------------- what is built
    private void becomes(Pair pair) {
        boolean isSameShape = PreviewSource.hasModel(pair.then()) && pair.now().isSolidRender(view, pos)
                && pair.then().isSolidRender(view, pos);
        if (!isSameShape) dress = pair.then();
        model(isSameShape ? pair.then() : pair.now(), Kind.BECOMES);
        dress = null;
    }

    private void model(BlockState state, Kind kind) {
        if (isBuried(state)) return;
        begin(kind, pos.getX(), pos.getY(), pos.getZ());
        isTurf = state.is(BlockTags.DIRT);
        if (!PreviewSource.hasModel(state)) {
            isClear = false;
            int light = LevelRenderer.getLightColor(view, state, pos);
            source.shapes().getOrDefault(state, List.of()).forEach(quad -> shape(quad, light));
            return;
        }
        var model = blocks.getBlockModel(state);
        var data = model.getModelData(view, pos, state, view.getModelData(pos));
        random.setSeed(state.getSeed(pos));
        isClear = model.getRenderTypes(state, random, data).contains(RenderType.translucent());
        texture = source.atlas();
        pose.pushPose();
        blocks.renderBatched(state, pos, view, pose, recorder, true, random, data, null);
        pose.popPose();
        recorder.end();
        if (part != null) part.turnRound(quadsBefore);
    }

    private void shape(ShapeQuad quad, int light) {
        texture = quad.texture();
        System.arraycopy(quad.x(), 0, recorder.x, 0, QuadRecorder.CORNERS);
        System.arraycopy(quad.y(), 0, recorder.y, 0, QuadRecorder.CORNERS);
        System.arraycopy(quad.z(), 0, recorder.z, 0, QuadRecorder.CORNERS);
        System.arraycopy(quad.u(), 0, recorder.u, 0, QuadRecorder.CORNERS);
        System.arraycopy(quad.v(), 0, recorder.v, 0, QuadRecorder.CORNERS);
        System.arraycopy(quad.colour(), 0, recorder.colour, 0, QuadRecorder.CORNERS);
        Arrays.fill(recorder.light, light);
        take(recorder);
    }

    /** The game's liquids are built in the coordinates of their section. */
    private void liquid(BlockState state, Kind kind) {
        begin(kind, pos.getX() & ~SectionPos.SECTION_MASK, pos.getY() & ~SectionPos.SECTION_MASK, pos.getZ() & ~SectionPos.SECTION_MASK);
        isTurf = false;
        isClear = ItemBlockRenderTypes.getRenderLayer(state.getFluidState()) == RenderType.translucent();
        texture = source.atlas();
        blocks.renderLiquid(pos, view, recorder, state, state.getFluidState());
        recorder.end();
    }

    private void begin(Kind kind, int x, int y, int z) {
        this.kind = kind;
        fromX = x - centre.getX();
        fromY = y - centre.getY();
        fromZ = z - centre.getZ();
        part = null;
    }

    /** Most of a hill lies within it. */
    private boolean isBuried(BlockState state) {
        if (!state.isSolidRender(view, pos)) return false;
        for (var side : Direction.values()) {
            beside.setWithOffset(pos, side);
            if (!view.getBlockState(beside).isSolidRender(view, beside)) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------- the faces
    private void take(QuadRecorder quad) {
        PreviewSource.normal(quad, normal);
        if (dress != null) dress(quad, dress);
        boolean isTop = normal.y > 0.5F;
        int look = switch (kind) {
            case COMES -> isTurf && isTop && quad.tinted ? PreviewMesh.COMES_TURF : PreviewMesh.COMES;
            case GOES -> isTop ? PreviewMesh.GOES_TOP : PreviewMesh.GOES;
            case BECOMES -> PreviewMesh.BECOMES;
        };
        boolean comes = kind == Kind.COMES;
        if (part == null || part.comes != comes || part.texture != texture) {
            int x = SectionPos.blockToSectionCoord(pos.getX());
            int y = SectionPos.blockToSectionCoord(pos.getY());
            int z = SectionPos.blockToSectionCoord(pos.getZ());
            part = parts.computeIfAbsent(new PartKey(comes, texture, SectionPos.asLong(x, y, z)),
                    key -> new Part(comes, texture, box(x, y, z)));
            quadsBefore = part.quads();
        }
        part.add(isClear ? look | PreviewMesh.CLEAR : look, quad, fromX, fromY, fromZ);
        quads++;
    }

    private static AABB box(int sectionX, int sectionY, int sectionZ) {
        var corner = SectionPos.of(sectionX, sectionY, sectionZ).origin();
        return AABB.encapsulatingFullBlocks(corner, corner.offset(SectionPos.SECTION_MAX_INDEX, SectionPos.SECTION_MAX_INDEX,
                SectionPos.SECTION_MAX_INDEX)).inflate(REACH_BLOCKS);
    }

    /** Lays the other block's face over this one, as it would lie on a full block. */
    private void dress(QuadRecorder quad, BlockState state) {
        var side = Direction.getNearest(normal.x, normal.y, normal.z);
        var face = faces.computeIfAbsent(state, this::faces)[side.get3DDataValue()];
        int tint = face.tint() < 0 ? -1 : Minecraft.getInstance().getBlockColors().getColor(state, view, pos, face.tint());
        int colour = PreviewSource.shaded(FastColor.ABGR32.color(255, FastColor.ARGB32.blue(tint), FastColor.ARGB32.green(tint),
                FastColor.ARGB32.red(tint)), view.getShade(side, true));
        for (int corner = 0; corner < QuadRecorder.CORNERS; corner++) {
            float x = quad.x[corner];
            float z = quad.z[corner];
            float across = switch (side) {
                case NORTH -> 1 - x;
                case WEST -> z;
                case EAST -> 1 - z;
                default -> x;
            };
            float down = side.getAxis() == Direction.Axis.Y ? z : 1 - quad.y[corner];
            quad.u[corner] = face.sprite().getU(Mth.clamp(across, 0, 1));
            quad.v[corner] = face.sprite().getV(Mth.clamp(down, 0, 1));
            quad.colour[corner] = colour;
        }
        texture = source.atlas();
    }

    private Face[] faces(BlockState state) {
        var model = blocks.getBlockModel(state);
        var found = new Face[Direction.values().length];
        for (var side : Direction.values()) {
            var quads = model.getQuads(state, side, random, ModelData.EMPTY, null);
            found[side.get3DDataValue()] = quads.isEmpty() ? new Face(model.getParticleIcon(ModelData.EMPTY), -1)
                    : new Face(quads.getFirst().getSprite(), quads.getFirst().getTintIndex());
        }
        return found;
    }
}
