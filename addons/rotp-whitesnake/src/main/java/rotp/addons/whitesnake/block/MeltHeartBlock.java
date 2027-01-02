package rotp.addons.whitesnake.block;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.MobStandAI;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.api.world.FinishedChunks;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.DamageUtil;
import com.mojang.serialization.MapCodec;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.blockentity.MeltHeartBlockEntity;
import rotp.addons.whitesnake.entity.WhitesnakeEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class MeltHeartBlock extends BaseEntityBlock {
    public static final IntegerProperty LAYERS =
            IntegerProperty.create("layers", 1, 8);
    public static final IntegerProperty AGE =
            IntegerProperty.create("age", 0, 4);
    public static final MapCodec<MeltHeartBlock> CODEC =
            simpleCodec(MeltHeartBlock::new);
    private static final int PATCH_GAP_BLOCKS = 2;
    private static final int PATCH_MAX_BLOCKS = 1024;

    private static final VoxelShape[] SHAPE_BY_LAYER =
            new VoxelShape[9];

    static {
        SHAPE_BY_LAYER[0] = Shapes.empty();
        for (int layer = 1; layer <= 8; layer++) {
            SHAPE_BY_LAYER[layer] =
                    box(
                            0.0D,
                            0.0D,
                            0.0D,
                            16.0D,
                            layer * 2.0D,
                            16.0D);
        }
    }

    public MeltHeartBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(
                stateDefinition.any()
                        .setValue(LAYERS, 1)
                        .setValue(AGE, 0));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(
            StateDefinition.Builder<
                            net.minecraft.world.level.block.Block,
                            BlockState>
                    builder) {
        builder.add(LAYERS, AGE);
    }

    @Override
    public BlockEntity newBlockEntity(
            BlockPos position, BlockState state) {
        return new MeltHeartBlockEntity(position, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type) {
        return level.isClientSide()
                ? null
                : createTickerHelper(
                        type,
                        WhitesnakeAddon.MELT_HEART_BLOCK_ENTITY.get(),
                        MeltHeartBlockEntity::serverTick);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(
            BlockState state,
            BlockGetter level,
            BlockPos position,
            CollisionContext context) {
        return SHAPE_BY_LAYER[state.getValue(LAYERS)];
    }

    @Override
    protected VoxelShape getCollisionShape(
            BlockState state,
            BlockGetter level,
            BlockPos position,
            CollisionContext context) {
        return SHAPE_BY_LAYER[state.getValue(LAYERS) - 1];
    }

    @Override
    protected VoxelShape getOcclusionShape(
            BlockState state,
            BlockGetter level,
            BlockPos position) {
        return SHAPE_BY_LAYER[state.getValue(LAYERS)];
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected boolean canSurvive(
            BlockState state, LevelReader level, BlockPos position) {
        return true;
    }

    @Override
    protected boolean isPathfindable(
            BlockState state,
            PathComputationType pathComputationType) {
        return pathComputationType == PathComputationType.LAND
                && state.getValue(LAYERS) < 5;
    }

    @Nullable
    private static UUID ownerId(Level level, BlockPos position) {
        return level.getBlockEntity(position) instanceof MeltHeartBlockEntity melt ? melt.ownerId() : null;
    }

    // the Whitesnake user whose Stand put the melt there: a player, or on a server a creature too
    @Nullable
    private static LivingEntity owner(Level level, BlockPos position) {
        UUID owner = ownerId(level, position);
        if (owner == null) {
            return null;
        }
        if (level instanceof ServerLevel server && server.getEntity(owner) instanceof LivingEntity user) {
            return user;
        }
        return level.getPlayerByUUID(owner);
    }

    @Nullable
    private static StandPower ownersStand(Level level, BlockPos position) {
        LivingEntity user = owner(level, position);
        return WhitesnakeAddon.hasWhitesnakePower(user) ? StandPower.get(user) : null;
    }

    // A player's melt spares him, his own creatures and his team. UF4-CG-D07: a creature's melt spares whom its Stand's
    // own blows spare: its owner and his friends, and for a Stand-only creature (a maid) all but whom it may fight. A
    // client knows no bonds and moves only its own player: there the melt lets through the players the server listed
    // (MeltHeartBlockEntity#sparedPlayers).
    public static boolean spares(Level level, BlockPos position, LivingEntity living) {
        if (!(level instanceof ServerLevel)) {
            return level.getBlockEntity(position) instanceof MeltHeartBlockEntity melt && melt.sparesOnClient(living);
        }
        LivingEntity user = owner(level, position);
        if (user == null) {
            return false;
        }
        LivingEntity being = StandUtil.getStandUser(living);
        if (!(user instanceof Mob creature)) {
            return being == user || user.isAlliedTo(being) || being.isAlliedTo(user);
        }
        return !DamageUtil.isNotFriendlyFire(creature, being)
                || MobStandAI.standOnly(creature) && !MobStandAI.mayStandStrike(creature, living);
    }

    // its own user breaks one with an empty hand: the whole patch goes
    @Override
    public boolean onDestroyedByPlayer(
            BlockState state,
            Level level,
            BlockPos position,
            Player player,
            boolean willHarvest,
            FluidState fluid) {
        if (level instanceof ServerLevel server
                && player.getMainHandItem().isEmpty()
                && player.getUUID().equals(ownerId(level, position))) {
            clearPatch(server, position, player.getUUID());
        }
        return super.onDestroyedByPlayer(state, level, position, player, willHarvest, fluid);
    }

    // the drops fall scattered, so melt within PATCH_GAP_BLOCKS of melt is one patch
    private static void clearPatch(ServerLevel level, BlockPos start, UUID owner) {
        Set<BlockPos> patch = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        patch.add(start);
        open.add(start);
        while (!open.isEmpty() && patch.size() < PATCH_MAX_BLOCKS) {
            BlockPos from = open.remove();
            for (BlockPos near : BlockPos.withinManhattan(from, PATCH_GAP_BLOCKS, PATCH_GAP_BLOCKS, PATCH_GAP_BLOCKS)) {
                if (!patch.contains(near) && FinishedChunks.isReady(level, near) && owner.equals(ownerId(level, near))) {
                    BlockPos found = near.immutable();
                    patch.add(found);
                    open.add(found);
                }
            }
        }
        patch.remove(start);
        for (BlockPos melt : patch) {
            level.removeBlock(melt, false);
        }
    }

    @Override
    protected void entityInside(
            BlockState state,
            Level level,
            BlockPos position,
            Entity entity) {
        if (!(entity instanceof LivingEntity living)
                || !living.isAlive()
                || living instanceof WhitesnakeEntity
                || WhitesnakeAddon.hasWhitesnakePower(living)
                || spares(level, position, living)) {
            return;
        }

        // It sticks like a cobweb whether or not time goes on; both sides move a player by it.
        living.makeStuckInBlock(
                state, new Vec3(0.8D, 0.75D, 0.8D));
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        LivingEntity user = owner(server, position);
        if (user == null ? StoppedTime.isStillAt(server, new ChunkPos(position)) : StoppedTime.holds(user)) {
            return;
        }
        living.addEffect(new MobEffectInstance(
                MobEffects.MOVEMENT_SLOWDOWN,
                100,
                2,
                true,
                false,
                false));
        living.addEffect(new MobEffectInstance(
                MobEffects.BLINDNESS,
                100,
                0,
                true,
                false,
                false));
        living.addEffect(new MobEffectInstance(
                MobEffects.WEAKNESS,
                100,
                0,
                true,
                false,
                false));
        living.setSwimming(true);
        if (living.isAlive()) {
            // the melt's owner is the Whitesnake user whose Stand put it there: its damage takes his Stand's share
            try (var running = StandDamageContext.enter(ownersStand(level, position))) {
                living.hurt(
                        DamageUtil.make(level, DamageTypes.MAGIC),
                        0.5F);
            }
        }
    }

    @Override
    protected void randomTick(
            BlockState state,
            ServerLevel level,
            BlockPos position,
            RandomSource random) {
        int age = state.getValue(AGE);
        if (age >= 4) {
            level.removeBlock(position, false);
        }
        else {
            level.setBlockAndUpdate(
                    position, state.setValue(AGE, age + 1));
        }
    }
}
