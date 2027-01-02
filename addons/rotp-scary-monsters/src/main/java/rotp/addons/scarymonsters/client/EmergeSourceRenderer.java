package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

/**
 * The source a disguised dinosaur leaves when it comes out (design 0.6.3, N3). The server has already taken it back,
 * so this draws a copy from the synced look and shrinks it to nothing over 0.3 s, with its break particles, while the
 * dinosaur plays its emerge clip.
 */
@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID, value = Dist.CLIENT)
final class EmergeSourceRenderer {
    private static final int ENTITY_PARTICLES = 12;
    private static final Map<ScaryDinosaurEntity, Copy> COPIES = new WeakHashMap<>();

    private record Piece(BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {}

    private record Copy(long tick, List<Piece> blocks, @Nullable Entity entity) {}

    private EmergeSourceRenderer() {}

    @SubscribeEvent
    static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) COPIES.keySet().removeIf(dinosaur -> dinosaur.level() == event.getLevel());
    }

    static void render(ScaryDinosaurEntity dinosaur, float partialTick, PoseStack poseStack, MultiBufferSource buffer) {
        long tick = dinosaur.getEmergeTick();
        Level level = dinosaur.level();
        float scale = DinosaurPresentation.sourceShrink(level.getGameTime(), partialTick, tick);
        if (scale < 0.0F) {
            COPIES.remove(dinosaur);
            return;
        }
        Copy copy = COPIES.get(dinosaur);
        if (copy == null || copy.tick() != tick) {
            copy = copy(level, dinosaur.getEmergeSource(), tick);
            COPIES.put(dinosaur, copy);
            burst(level, copy);
        }
        double x = Mth.lerp(partialTick, dinosaur.xo, dinosaur.getX());
        double y = Mth.lerp(partialTick, dinosaur.yo, dinosaur.getY());
        double z = Mth.lerp(partialTick, dinosaur.zo, dinosaur.getZ());
        Minecraft minecraft = Minecraft.getInstance();
        for (Piece piece : copy.blocks()) {
            BlockPos pos = piece.pos();
            int light = LevelRenderer.getLightColor(level, pos);
            poseStack.pushPose();
            poseStack.translate(pos.getX() - x + 0.5D, pos.getY() - y + 0.5D, pos.getZ() - z + 0.5D);
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-0.5D, -0.5D, -0.5D);
            if (piece.state().getRenderShape() == RenderShape.MODEL) {
                minecraft.getBlockRenderer().renderSingleBlock(piece.state(), poseStack, buffer, light,
                        OverlayTexture.NO_OVERLAY);
            }
            if (piece.blockEntity() != null) {
                minecraft.getBlockEntityRenderDispatcher().renderItem(piece.blockEntity(), poseStack, buffer, light,
                        OverlayTexture.NO_OVERLAY);
            }
            poseStack.popPose();
        }
        Entity entity = copy.entity();
        if (entity == null) return;
        float half = entity.getBbHeight() * 0.5F;
        poseStack.pushPose();
        poseStack.translate(entity.getX() - x, entity.getY() - y + half, entity.getZ() - z);
        poseStack.scale(scale, scale, scale);
        poseStack.translate(0.0D, -half, 0.0D);
        try {
            minecraft.getEntityRenderDispatcher().render(entity, 0.0D, 0.0D, 0.0D, entity.getYRot(), 1.0F, poseStack,
                    buffer, LevelRenderer.getLightColor(level, entity.blockPosition()));
        } catch (RuntimeException error) {
            // another mod's entity that cannot be drawn outside its level: the dinosaur still emerges
            JojoMod.getLogger().warn("Could not draw the emerging source {}", entity.getType(), error);
            COPIES.put(dinosaur, new Copy(tick, copy.blocks(), null));
        } finally {
            poseStack.popPose();
        }
    }

    private static Copy copy(Level level, CompoundTag look, long tick) {
        List<Piece> blocks = new ArrayList<>();
        Entity entity = null;
        if (look.contains("BlockState") && look.contains("BlockPos")) {
            BlockState state = Block.stateById(look.getInt("BlockState"));
            BlockPos pos = BlockPos.of(look.getLong("BlockPos"));
            if (!state.isAir()) {
                blocks.add(piece(level, pos, state));
                // the server takes a bed whole (both halves, N1); its look names one of them
                if (state.getBlock() instanceof BedBlock) {
                    BedPart other = state.getValue(BedBlock.PART) == BedPart.HEAD ? BedPart.FOOT : BedPart.HEAD;
                    blocks.add(piece(level, pos.relative(BedBlock.getConnectedDirection(state)),
                            state.setValue(BedBlock.PART, other)));
                }
            }
        } else if (look.contains("EntityType")) {
            entity = entity(level, look.getString("EntityType"), look.getCompound("Entity"));
        }
        return new Copy(tick, List.copyOf(blocks), entity);
    }

    private static Piece piece(Level level, BlockPos pos, BlockState state) {
        BlockEntity blockEntity = null;
        if (state.getBlock() instanceof EntityBlock block) {
            try {
                blockEntity = block.newBlockEntity(pos, state);
                if (blockEntity != null) blockEntity.setLevel(level);
            } catch (RuntimeException error) {
                LogOnce.debug(JojoMod.getLogger(), state.getBlock(), "Block entity of {} cannot be made for the emerge effect",
                        state.getBlock(), error);
                blockEntity = null;
            }
        }
        return new Piece(pos, state, blockEntity);
    }

    @Nullable
    private static Entity entity(Level level, String typeId, CompoundTag look) {
        ResourceLocation id = ResourceLocation.tryParse(typeId);
        if (id == null || look.isEmpty()) return null;
        try {
            Entity entity = BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(type -> type.create(level)).orElse(null);
            if (entity == null) return null;
            entity.load(DinosaurPresentation.sourceEntityTag(look));
            return entity;
        } catch (RuntimeException error) {
            JojoMod.getLogger().warn("Could not copy the emerging source {}", id, error);
            return null;
        }
    }

    private static void burst(Level level, Copy copy) {
        Minecraft minecraft = Minecraft.getInstance();
        for (Piece piece : copy.blocks()) minecraft.particleEngine.destroy(piece.pos(), piece.state());
        Entity entity = copy.entity();
        if (entity == null) return;
        ItemStack stack = entity.getPickResult();
        ParticleOptions particle = stack != null && !stack.isEmpty()
                ? new ItemParticleOption(ParticleTypes.ITEM, stack) : ParticleTypes.POOF;
        for (int i = 0; i < ENTITY_PARTICLES; i++) {
            level.addParticle(particle, entity.getRandomX(0.5D), entity.getRandomY(), entity.getRandomZ(0.5D),
                    0.0D, 0.05D, 0.0D);
        }
    }
}
