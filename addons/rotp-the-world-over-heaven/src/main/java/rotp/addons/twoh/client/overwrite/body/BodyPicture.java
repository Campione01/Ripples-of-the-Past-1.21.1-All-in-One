package rotp.addons.twoh.client.overwrite.body;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.body.BodyChest;
import rotp.addons.twoh.overwrite.conversion.body.BodyMining;
import rotp.addons.twoh.overwrite.conversion.body.BodyShape;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;

/**
 * How a being is drawn that is a block or looks like one: as the game draws a block that falls or is pushed, with whatever its
 * block entity adds to that.
 */
final class BodyPicture {
    /** What the game sends a box that opens or closes, with the number of those who look into it. */
    private static final int LID_EVENT = 1;
    /** Only until their level is left: a block entity in here knows that, and so everybody who is in it. */
    private static final Map<LivingEntity, BodyPicture> PICTURES = new WeakHashMap<>();
    /** Blocks whose own code cannot do it away from a cell of the world. */
    private static final Set<Block> UNABLE = ConcurrentHashMap.newKeySet();

    private final Block block;
    private List<Part> parts = List.of();
    /** For each part what draws the rest of it, or null. */
    private List<BlockEntity> entities = List.of();
    private boolean box;
    private boolean open;
    /** Of one that only looks like a block: what it looks like, and where the front of that is. */
    @Nullable private BlockState look;
    @Nullable private Direction front;

    private BodyPicture(Block block) {
        this.block = block;
    }

    static BodyPicture of(WalkingBody body) {
        BodyPicture picture = of(body.being(), body.block().getBlock());
        if (picture.parts != body.parts()) picture.take(body.being(), body.parts());
        return picture;
    }

    /** For a being that only looks like this block, which turns with it as that of a walking one does. */
    static BodyPicture of(LivingEntity being, BlockState look) {
        BodyPicture picture = of(being, look.getBlock());
        Direction side = BodyShape.side(picture.front, being);
        if (picture.look != look || picture.front != side) {
            picture.look = look;
            picture.front = side;
            picture.take(being, WholeBlock.parts(BlockPos.ZERO, BodyShape.turned(look, side)));
        }
        return picture;
    }

    private static BodyPicture of(LivingEntity being, Block block) {
        BodyPicture picture = PICTURES.get(being);
        if (picture != null && picture.block == block) return picture;
        BodyPicture made = new BodyPicture(block);
        PICTURES.put(being, made);
        return made;
    }

    /** The level is left, and whoever was drawn there is not drawn again. */
    static void forgetAll() {
        PICTURES.clear();
    }

    /** The same block may only have turned. */
    private void take(LivingEntity being, List<Part> now) {
        List<BlockEntity> drawing = new ArrayList<>();
        for (int i = 0; i < now.size(); i++) {
            BlockState state = now.get(i).state();
            BlockEntity entity = i < entities.size() ? entities.get(i) : make(being, state);
            if (entity != null) entity.setBlockState(state);
            drawing.add(entity);
        }
        parts = now;
        entities = drawing;
        box = BodyChest.holds(now.getFirst().state());
    }

    @Nullable
    private static BlockEntity make(LivingEntity being, BlockState state) {
        if (!(state.getBlock() instanceof EntityBlock made) || UNABLE.contains(state.getBlock())) return null;
        try {
            BlockEntity entity = made.newBlockEntity(WalkingBody.cell(being), state);
            if (entity != null) entity.setLevel(being.level());
            return entity;
        }
        catch (RuntimeException failure) {
            giveUp(state, failure);
            return null;
        }
    }

    private static void giveUp(BlockState state, RuntimeException failure) {
        if (UNABLE.add(state.getBlock())) {
            LogUtils.getLogger().error("Only the model of {} is drawn while it walks about",
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()), failure);
        }
    }

    /**
     * Only a lid moves by itself here: what a machine does it does in a cell of the world.
     *
     * @param feet the middle of the floor of the block
     */
    void tick(LivingEntity being, Vec3 feet) {
        Level level = being.level();
        if (box) {
            boolean opens = BodyChest.isOpen(being);
            for (BlockEntity entity : entities) {
                if (entity == null) continue;
                if (opens != open) entity.triggerEvent(LID_EVENT, opens ? 1 : 0);
                tick(level, WalkingBody.cell(being), entity);
            }
            open = opens;
        }
        if (BodyParticles.areDue(level, feet)) animate(being, level, feet);
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> void tick(Level level, BlockPos cell, T entity) {
        BlockState state = entity.getBlockState();
        BlockEntityTicker<T> ticker = ((EntityBlock) state.getBlock()).getTicker(level, state, (BlockEntityType<T>) entity.getType());
        if (ticker != null) ticker.tick(level, cell, state, entity);
    }

    /** What the game lets a block do now and then for the eyes and ears of a player near it: flames, smoke, bubbles, a crackle. */
    private void animate(LivingEntity being, Level level, Vec3 feet) {
        BlockPos cell = WalkingBody.cell(being);
        for (Part part : parts) {
            BlockState state = part.state();
            BlockPos pos = cell.offset(part.pos());
            if (UNABLE.contains(state.getBlock())) continue;
            try {
                BodyParticles.make(feet, cell, () -> {
                    state.getBlock().animateTick(state, level, pos, level.random);
                    state.getFluidState().animateTick(level, pos, level.random);
                });
            }
            catch (RuntimeException failure) {
                giveUp(state, failure);
            }
        }
    }

    /** With its feet at the origin of the pose, in the light of the cell it is in. */
    void draw(LivingEntity being, PoseStack pose, MultiBufferSource buffers, float partialTick) {
        BlockPos cell = WalkingBody.cell(being);
        pose.pushPose();
        pose.translate(-0.5, 0, -0.5);
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            pose.pushPose();
            pose.translate(part.pos().getX(), part.pos().getY(), part.pos().getZ());
            BlockState state = part.state();
            if (open && state.hasProperty(BlockStateProperties.OPEN)) state = state.setValue(BlockStateProperties.OPEN, true);
            draw(being, state, entities.get(i), cell.offset(part.pos()), pose, buffers, partialTick);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void draw(LivingEntity being, BlockState state, @Nullable BlockEntity entity, BlockPos place, PoseStack pose,
            MultiBufferSource buffers, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = being.level();
        int stage = BodyMining.cracks(being);
        VertexConsumer cracks = stage < 0 ? null : new SheetedDecalTextureGenerator(
                minecraft.renderBuffers().crumblingBufferSource().getBuffer(ModelBakery.DESTROY_TYPES.get(stage)), pose.last(), 1);
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            pour(level, state, fluid, place, pose,
                    buffers.getBuffer(RenderTypeHelper.getMovingBlockRenderType(ItemBlockRenderTypes.getRenderLayer(fluid))));
        }
        if (state.getRenderShape() == RenderShape.MODEL) {
            BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
            for (RenderType type : model.getRenderTypes(state, RandomSource.create(state.getSeed(BlockPos.ZERO)), ModelData.EMPTY)) {
                tesselate(level, model, state, place, pose, buffers.getBuffer(RenderTypeHelper.getMovingBlockRenderType(type)), type);
            }
            if (cracks != null) tesselate(level, model, state, place, pose, cracks, null);
            // Blocks bring no outline of their own for a being that glows.
            if (buffers instanceof OutlineBufferSource) {
                tesselate(level, model, state, place, pose, buffers.getBuffer(RenderType.outline(TextureAtlas.LOCATION_BLOCKS)), null);
            }
        }
        if (entity != null && !UNABLE.contains(state.getBlock())) {
            draw(entity, LevelRenderer.getLightColor(level, state, place), pose, cracks == null ? buffers
                    : type -> type.affectsCrumbling() ? VertexMultiConsumer.create(cracks, buffers.getBuffer(type)) : buffers.getBuffer(type),
                    partialTick);
        }
    }

    /** @param type null for all layers of the model */
    private static void tesselate(Level level, BakedModel model, BlockState state, BlockPos place, PoseStack pose, VertexConsumer buffer,
            @Nullable RenderType type) {
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        pose.pushPose();
        // A flower stands somewhere else in every cell. One that walks would hop.
        Vec3 aside = state.getOffset(level, place);
        pose.translate(-aside.x, -aside.y, -aside.z);
        blocks.getModelRenderer().tesselateBlock(level, model, state, place, pose, buffer, false, RandomSource.create(),
                state.getSeed(BlockPos.ZERO), OverlayTexture.NO_OVERLAY, ModelData.EMPTY, type);
        pose.popPose();
    }

    private static <T extends BlockEntity> void draw(T entity, int light, PoseStack pose, MultiBufferSource buffers, float partialTick) {
        BlockEntityRenderer<T> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
        if (renderer == null) return;
        // One that breaks off leaves its own pose behind.
        PoseStack own = new PoseStack();
        own.last().pose().set(pose.last().pose());
        own.last().normal().set(pose.last().normal());
        try {
            renderer.render(entity, partialTick, own, buffers, light, OverlayTexture.NO_OVERLAY);
        }
        catch (RuntimeException failure) {
            giveUp(entity.getBlockState(), failure);
        }
    }

    /** The game draws a fluid into a chunk, without a pose. */
    private static void pour(Level level, BlockState state, FluidState fluid, BlockPos place, PoseStack pose, VertexConsumer buffer) {
        PoseStack.Pose at = pose.last();
        VertexConsumer posed = new VertexConsumerWrapper(buffer) {
            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                parent.addVertex(at, x, y, z);
                return this;
            }

            @Override
            public VertexConsumer setNormal(float x, float y, float z) {
                parent.setNormal(at, x, y, z);
                return this;
            }
        };
        Minecraft.getInstance().getBlockRenderer().renderLiquid(BlockPos.ZERO, new LoneFluidView(level, place, state), posed, state, fluid);
    }

    /** On a screen, in the light of that screen. */
    static void drawFlat(Level level, BlockPos place, BlockState block, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        FluidState fluid = block.getFluidState();
        pose.pushPose();
        pose.translate(-0.5, 0, -0.5);
        if (!fluid.isEmpty()) pour(level, block, fluid, place, pose, buffers.getBuffer(ItemBlockRenderTypes.getRenderLayer(fluid)));
        // What has no model of its own is drawn like its item, both halves at once.
        List<Part> parts = WholeBlock.parts(BlockPos.ZERO, block);
        for (Part part : block.getRenderShape() == RenderShape.MODEL ? parts : parts.subList(0, 1)) {
            pose.pushPose();
            pose.translate(part.pos().getX(), part.pos().getY(), part.pos().getZ());
            blocks.renderSingleBlock(part.state(), pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
        pose.popPose();
    }
}
