package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

class PlantBlock extends Block {
    static final String LOWER = "rokakaka_tree_lower", UPPER = "rokakaka_tree_upper";
    static final String SAPLING = "rokakaka_sapling", POT = "potted_rokakaka", EMPTY_POT = "cultivation_pot";
    static final String GRAFT = "grafted_orchard_branch", SOIL = "wall_eyes_soil", BURIAL = "wall_eyes_burial_soil";
    static final String SHRINE = "higashikata_shrine_stone";
    static final BooleanProperty BLESSED = BooleanProperty.create("blessed");
    static final IntegerProperty FRUITS = IntegerProperty.create("fruits", 0, 3);
    static final BooleanProperty HAS_BRANCH = BooleanProperty.create("has_branch");
    static final BooleanProperty FRUIT_READY = BooleanProperty.create("fruit_ready");
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final EnumProperty<Stage> STATE = EnumProperty.create("state", Stage.class);

    enum Stage implements StringRepresentable {
        ORDINARY, MUTATING, RIPE, MUTATED_RIPE, WITHERED;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    final String path;

    private PlantBlock(String path, Properties properties) {
        super(properties);
        this.path = path;
    }

    static PlantBlock create(String path, Properties properties) {
        properties.pushReaction(switch (path) {
            case SAPLING, EMPTY_POT, GRAFT -> PushReaction.DESTROY;
            default -> PushReaction.BLOCK;
        });
        return switch (path) {
            case SAPLING -> new Sapling(properties.randomTicks().noOcclusion());
            case LOWER -> new TreeRoot(properties.randomTicks().noOcclusion());
            case UPPER -> new Tree(UPPER, properties.noOcclusion().noLootTable());
            case POT -> new Potted(properties.randomTicks().noOcclusion());
            case EMPTY_POT, SHRINE -> new PlantBlock(path, properties.noOcclusion());
            case GRAFT -> new Graft(properties.randomTicks().noOcclusion());
            case SOIL -> new Soil(path, properties);
            case BURIAL -> new Burial(properties);
            default -> new PlantBlock(path, properties);
        };
    }

    private interface Stored extends EntityBlock {
        @Override
        default BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new PlantEntity(pos, state);
        }
    }

    private static class Soil extends PlantBlock {
        Soil(String path, Properties properties) {
            super(path, properties);
            registerDefaultState(defaultBlockState().setValue(BLESSED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BLESSED);
        }
    }

    private static final class Burial extends Soil implements Stored {
        Burial(Properties properties) {
            super(BURIAL, properties);
        }
    }

    private static final class Potted extends PlantBlock implements Stored {
        Potted(Properties properties) {
            super(POT, properties);
            registerDefaultState(defaultBlockState().setValue(FRUIT_READY, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FRUIT_READY);
        }
    }

    // Gold Experience checks this interface before calling BoneMealItem, even on a graft.
    private static class Growable extends PlantBlock implements BonemealableBlock {
        Growable(String path, Properties properties) {
            super(path, properties);
        }

        @Override
        public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
            return path.equals(SAPLING) || state.hasProperty(FRUITS) && state.getValue(FRUITS) < 3;
        }

        @Override
        public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
            return random.nextInt(4) == 0;
        }

        @Override
        public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
            PlantEntity plant = Plants.plant(level, pos);
            if (plant != null) plant.accelerate(level, false);
        }
    }

    private static final class Sapling extends Growable implements Stored {
        Sapling(Properties properties) {
            super(SAPLING, properties);
        }
    }

    private static class Tree extends Growable {
        Tree(String path, Properties properties) {
            super(path, properties);
            registerDefaultState(defaultBlockState().setValue(FRUITS, 0).setValue(HAS_BRANCH, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FRUITS, HAS_BRANCH);
        }
    }

    private static final class TreeRoot extends Tree implements Stored {
        TreeRoot(Properties properties) {
            super(LOWER, properties);
        }
    }

    private static final class Graft extends Growable implements Stored {
        Graft(Properties properties) {
            super(GRAFT, properties);
            registerDefaultState(defaultBlockState().setValue(STATE, Stage.ORDINARY));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, STATE);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            RokakakaParticles.nearRipe(state, level, pos, random);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!next.is(this) && level instanceof ServerLevel server
                    && level.getBlockEntity(pos) instanceof PlantEntity plant) plant.release(server);
            super.onRemove(state, level, pos, next, moved);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (path) {
            case LOWER, UPPER -> box(1, 0, 1, 15, 16, 15);
            case SAPLING -> box(5, 0, 5, 11, 10, 11);
            case POT -> box(3, 0, 3, 13, 15, 13);
            case EMPTY_POT -> box(3, 0, 3, 13, 7, 13);
            case GRAFT -> switch (state.getValue(FACING)) {
                case EAST -> box(0, 4, 4, 11, 13, 12);
                case WEST -> box(5, 4, 4, 16, 13, 12);
                case SOUTH -> box(4, 4, 0, 12, 13, 11);
                default -> box(4, 4, 5, 12, 13, 16);
            };
            default -> super.getShape(state, level, pos, context);
        };
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (state.hasProperty(FRUITS) && level instanceof ServerLevel && entity instanceof LivingEntity living
                && !living.isSpectator() && !living.isHolding(Items.SHEARS)) {
            living.hurt(level.damageSources().cactus(), 1.0F);
        }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return switch (path) {
            case LOWER, SAPLING -> {
                BlockState ground = level.getBlockState(pos.below());
                yield ground.is(BlockTags.DIRT) || ground.is(Blocks.MOSS_BLOCK);
            }
            case UPPER -> level.getBlockState(pos.below()).is(Content.block(LOWER));
            case GRAFT -> Plants.validLog(level.getBlockState(pos.relative(state.getValue(FACING).getOpposite())));
            default -> true;
        };
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        if (path.equals(LOWER) && side == Direction.UP && !neighbor.is(Content.block(UPPER))
                || !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, side, neighbor, level, pos, neighborPos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (path.equals(UPPER) && player.isCreative() && !level.isClientSide()
                && level.getBlockState(pos.below()).is(Content.block(LOWER))) {
            level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof PlantEntity plant) {
            plant.refresh(server);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof PlantEntity plant) plant.refresh(level);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        tick(state, level, pos, random);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PlantEntity plant) {
            if (path.equals(POT) && params.getParameter(LootContextParams.TOOL).getEnchantmentLevel(
                    params.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                            .getOrThrow(Enchantments.SILK_TOUCH)) > 0) {
                ItemStack portable = new ItemStack(Content.item(POT));
                plant.saveToItem(portable, params.getLevel().registryAccess());
                return List.of(portable);
            }
            if (path.equals(BURIAL)) {
                List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
                if (!plant.first.isEmpty()) drops.add(plant.first.copy());
                if (!plant.second.isEmpty()) drops.add(plant.second.copy());
                return drops;
            }
        }
        return super.getDrops(state, params);
    }

    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion,
            BiConsumer<ItemStack, BlockPos> drops) {
        if (path.equals(UPPER) && level.getBlockState(pos.below()).is(Content.block(LOWER))) {
            level.getBlockState(pos.below()).onExplosionHit(level, pos.below(), explosion, drops);
            return;
        }
        boolean skipStick = path.equals(LOWER) && state.getValue(FRUITS) > 0
                || path.equals(POT) && !state.getValue(FRUIT_READY);
        super.onExplosionHit(state, level, pos, explosion, (stack, location) -> {
            if (!skipStick || !stack.is(Items.STICK)) drops.accept(stack, location);
        });
    }
}
