package rotp.addons.spin.cholla;

import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.ItemAbilities;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.ability.SpinTechniques;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaHarvestConfig;
import rotp.addons.spin.item.SteelBallItem;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinSkill;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;

public final class ChollaBlock extends BaseEntityBlock implements BonemealableBlock {
    public static final IntegerProperty BARBS = IntegerProperty.create("barbs", 0, 3);
    private static final MapCodec<ChollaBlock> CODEC = simpleCodec(ChollaBlock::new);
    private static final VoxelShape OUTLINE = box(2, 0, 2, 14, 16, 14);

    public ChollaBlock(Properties properties) {
        super(properties.noCollission());
        registerDefaultState(stateDefinition.any().setValue(BARBS, 3));
    }

    @Override
    protected MapCodec<ChollaBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BARBS);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ChollaBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(BlockTags.DEAD_BUSH_MAY_PLACE_ON);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, side, neighbor, level, pos, neighborPos);
    }

    @Override
    @Nullable
    public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return state.getValue(BARBS) > 0 && ChollaHarvestConfig.CONTACT_ENABLED.get() ? PathType.DAMAGE_OTHER : null;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        // A Stand or Hamon barrage can break the block on the very tick that starts the tell.
        if (!replacement.is(this) && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof ChollaBlockEntity plant && plant.finishingStrike()) {
            ChollaField.get(server).finishStrike(plant);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel server) || safeTool(server, player.getMainHandItem())
                || !(level.getBlockEntity(pos) instanceof ChollaBlockEntity plant)) return;
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof SteelBallItem && ChollaConfig.SPIN.get() && ChollaConfig.SPIN_ENABLED.get()) {
            ChollaSpin.strike(server, plant, player, SteelBallItem.isChipped(held));
        } else {
            plant.directHit(server, player);
        }
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel server && !ChollaSpin.charged(projectile)
                && level.getBlockEntity(hit.getBlockPos()) instanceof ChollaBlockEntity plant) {
            ChollaSpin.touch(server, plant, projectile);
        }
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(level instanceof ServerLevel server) || state.getValue(BARBS) == 0) return;
        if (entity instanceof Projectile projectile) {
            if (level.getBlockEntity(pos) instanceof ChollaBlockEntity plant) ChollaSpin.touch(server, plant, projectile);
            return;
        }
        // Clippings drop inside the plant. They must not destroy themselves or draw a volley at the drop.
        if (entity instanceof ItemEntity drop && drop.getItem().is(ChollaContent.NEEDLE_ITEM.get())) return;
        if (entity.isSpectator() || entity instanceof Player player && player.isCreative()
                || !ChollaHarvestConfig.CONTACT_ENABLED.get()
                || !level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        ChollaConfig.ACTIVE_RADIUS.get())) return;

        double speed = entity.getKnownMovement().length();
        if (speed < ChollaHarvestConfig.CONTACT_MIN_SPEED.get()) return;
        if (level.getBlockEntity(pos) instanceof ChollaBlockEntity plant) {
            plant.directHit(server, entity);
        }
        double damage = Math.min(ChollaHarvestConfig.CONTACT_DAMAGE_MAX.get(),
                ChollaHarvestConfig.CONTACT_DAMAGE_MIN.get() + speed * ChollaHarvestConfig.CONTACT_DAMAGE_PER_SPEED.get());
        if (damage > 0) entity.hurt(level.damageSources().cactus(), (float) damage);
        int ticks = ChollaHarvestConfig.CONTACT_SLOWNESS_TICKS.get();
        if (ticks > 0 && entity instanceof LivingEntity living && living.isAlive()) ChollaLessons.snag(living, ticks);
    }

    private static boolean safeTool(ServerLevel level, ItemStack tool) {
        if (tool.isEmpty()) return false;
        if (ChollaHarvestConfig.ALLOW_SHEARS_HARVEST.get() && tool.canPerformAction(ItemAbilities.SHEARS_DIG)) return true;
        return ChollaHarvestConfig.ALLOW_SILK_TOUCH_HARVEST.get() && tool.getEnchantmentLevel(
                level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH)) > 0;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (!safeTool(params.getLevel(), params.getParameter(LootContextParams.TOOL))) return List.of();
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ChollaBlockEntity plant) {
            drops.forEach(drop -> keepNeedles(plant, drop));
        }
        return drops;
    }

    // A clipped plant keeps its reserve in the item, or replanting would refill it at once.
    private ItemStack keepNeedles(ChollaBlockEntity plant, ItemStack drop) {
        if (drop.is(asItem()) && plant.needles() < ChollaConfig.MAX_NEEDLES.get()) {
            var tag = new CompoundTag();
            tag.putInt("Needles", plant.needles());
            BlockItem.setBlockEntityData(drop, ChollaContent.PLANT.get(), tag);
        }
        return drop;
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var data = context.getItemInHand().get(DataComponents.BLOCK_ENTITY_DATA);
        var tag = data == null ? null : data.copyTag();
        return tag != null && tag.contains("Needles")
                ? defaultBlockState().setValue(BARBS, ChollaBlockEntity.barbs(tag.getInt("Needles")))
                : defaultBlockState();
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
            @Nullable BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        // This hook runs after a successful break and receives the tool from before its durability loss.
        if (!(level instanceof ServerLevel server) || state.getValue(BARBS) == 0 || safeTool(server, tool)) return;
        float damage = ChollaHarvestConfig.BREAK_DAMAGE.get().floatValue();
        if (damage > 0) player.hurt(server.damageSources().cactus(), damage);
        int count = ChollaHarvestConfig.RECOIL_NEEDLES.get();
        if (count > 0) ChollaVolley.recoil(server, Vec3.atCenterOf(pos), count);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        var rules = ChollaHarvestRules.effective(level.isClientSide());
        if (stack.canPerformAction(ItemAbilities.SHEARS_HARVEST) && state.getValue(BARBS) > 0 && rules.shearClipping()) {
            if (level.isClientSide()) return ItemInteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof ChollaBlockEntity plant) || plant.needles() <= 0
                    || !mayHarvest(stack, state, level, pos, player, hit) || level.getBlockEntity(pos) != plant) {
                return ItemInteractionResult.FAIL;
            }
            int clipped = plant.spend(ChollaHarvestConfig.SHEAR_NEEDLES.get());
            if (clipped <= 0) return ItemInteractionResult.FAIL;
            popResource(level, pos, new ItemStack(ChollaContent.NEEDLE_ITEM.get(), clipped));
            stack.hurtAndBreak(ChollaHarvestConfig.SHEAR_WEAR.get(), player, LivingEntity.getSlotForHand(hand));
            level.playSound(null, pos, SoundEvents.BEEHIVE_SHEAR, SoundSource.BLOCKS, 1.0F, 1.0F);
            level.gameEvent(player, GameEvent.SHEAR, pos);
            return ItemInteractionResult.CONSUME;
        }
        if (!stack.is(SpinAddon.STEEL_BALL.get()) || !rules.spinHarvest()
                || SpinTechniques.prefersOffhandShield(player, hand)
                || !SpinData.of(player).map(data -> data.hasSkill(player, SpinSkill.UNEXPECTED_USAGES)).orElse(false)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level.isClientSide()) return ItemInteractionResult.SUCCESS;
        float cost = ChollaHarvestConfig.SPIN_HARVEST_COST.get().floatValue();
        if (!SpinData.hasEnergy(player, cost) || !mayHarvest(stack, state, level, pos, player, hit)
                || !(level.getBlockEntity(pos) instanceof ChollaBlockEntity plant)) {
            return ItemInteractionResult.FAIL;
        }
        ItemStack uprooted = keepNeedles(plant, new ItemStack(this));
        if (!level.destroyBlock(pos, false, player)) return ItemInteractionResult.FAIL;
        CrazyDRestoreTerrainAbility.rememberBrokenBlock(level, pos, state, Optional.empty(), List.of(uprooted));
        SpinData.consumeEnergy(player, cost);
        SpinData.sync(player);
        popResource(level, pos, uprooted);
        return ItemInteractionResult.CONSUME;
    }

    private static boolean mayHarvest(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        return player instanceof ServerPlayer user && player.isAlive() && !player.isSpectator()
                && level.mayInteract(player, pos) && player.mayUseItemAt(pos, hit.getDirection(), stack)
                && !CommonHooks.fireBlockBreak(level, user.gameMode.getGameModeForPlayer(), user, pos, state).isCanceled()
                && level.getBlockState(pos) == state;
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        // Only the server knows the exact reserve. Nine needles and twelve share the same barbs stage.
        return ChollaHarvestConfig.BONE_MEAL_REGROW_NEEDLES.get() > 0 && (level.isClientSide()
                || level.getBlockEntity(pos) instanceof ChollaBlockEntity plant && plant.needles() < ChollaConfig.MAX_NEEDLES.get());
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        return true;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos) instanceof ChollaBlockEntity plant) {
            plant.replenish(ChollaHarvestConfig.BONE_MEAL_REGROW_NEEDLES.get());
        }
    }
}
