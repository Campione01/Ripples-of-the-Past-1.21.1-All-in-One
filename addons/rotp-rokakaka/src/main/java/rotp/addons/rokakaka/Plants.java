package rotp.addons.rokakaka;

import static rotp.addons.rokakaka.PlantBlock.*;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Plants {
    static final TagKey<Block> LOGS = TagKey.create(Registries.BLOCK, RokakakaAddon.id("graftable_orchard_logs"));
    static final TagKey<Item> FRUIT = TagKey.create(Registries.ITEM, RokakakaAddon.id("wall_eyes_buriable_fruits"));
    static final ResourceKey<PoiType> BLESSING = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE,
            RokakakaAddon.id("wall_eyes_blessing"));
    static final ResourceLocation BUBBLE = ResourceLocation.fromNamespaceAndPath("rotp_sw", "plunder_bubble");
    private static final String SNIPPED = "rotp_rokakaka:snipped";
    private static final String LOUPE = "message.rotp_rokakaka.loupe.";

    private Plants() {}

    static void configure(ModConfigSpec.Builder builder) {
        // Fixed growth periods and one fruit per pot.
    }

    static void register(IEventBus bus) {
        DeferredRegister<PoiType> pois = DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, RokakakaAddon.MOD_ID);
        pois.register(BLESSING.location().getPath(), () -> new PoiType(Set.of(
                bless(Content.block(SOIL).defaultBlockState()), bless(Content.block(BURIAL).defaultBlockState())), 0, 16));
        pois.register(bus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Plants::use);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Plants::grow);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Plants::impact);
    }

    static boolean blessed(BlockState state) {
        return state.hasProperty(BLESSED) && state.getValue(BLESSED);
    }

    static BlockState bless(BlockState state) {
        return state.setValue(BLESSED, true);
    }

    static BlockState ripeTree(BlockState state) {
        return ripeTree(state, 1);
    }

    static BlockState ripeTree(BlockState state, int count) {
        return state.setValue(FRUITS, count).setValue(HAS_BRANCH, true);
    }

    static PlantEntity plant(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(Content.block(UPPER))) pos = pos.below();
        return level.getBlockEntity(pos) instanceof PlantEntity plant ? plant : null;
    }

    /** Checks the last six minutes of a mutating graft without advancing growth or loading chunks. */
    public static boolean nearRipe(Level level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof PlantEntity plant
                && plant.nearRipe(level.getGameTime());
    }

    static boolean validLog(BlockState state) {
        return state.is(LOGS) && !(state.getBlock() instanceof CactusBlock);
    }

    private static void grow(BonemealEvent event) {
        if (event.getStack().isEmpty() && event.getPlayer() != null && event.getLevel() instanceof ServerLevel level
                && event.getState().getBlock() instanceof PlantBlock) {
            PlantEntity plant = plant(level, event.getPos());
            event.setSuccessful(plant != null && plant.accelerate(level, true));
        }
    }

    private static void use(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (player.isShiftKeyDown() || player.isSpectator() || !player.isAlive()
                || event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        ItemStack stack = event.getItemStack();
        boolean branch = stack.is(Content.item("rokakaka_branch")) && (validLog(state) || state.is(Content.block(EMPTY_POT)));
        boolean loupe = stack.is(Content.item("appraiser_loupe")) && state.getBlock() instanceof PlantBlock
                && !state.is(Content.block(SHRINE)) && !state.is(Content.block("wall_eyes_ridge"));
        boolean bare = event.getHand() == InteractionHand.MAIN_HAND && stack.isEmpty();
        boolean pick = (bare || stack.is(Items.SHEARS))
                && (state.hasProperty(FRUITS) || state.is(Content.block(GRAFT)) || state.is(Content.block(POT)));
        boolean bury = state.is(Content.block(BURIAL)) && blessed(state) && (bare || buriable(stack));
        if (!branch && !loupe && !pick && !bury && !(bare && state.is(Content.block(SHRINE)))) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
        if (!(player instanceof ServerPlayer user) || !(level instanceof ServerLevel server)
                || !level.mayInteract(player, pos)) return;
        if (loupe) {
            user.displayClientMessage(appraise(server, pos), true);
            return;
        }
        Direction face = event.getHitVec().getDirection();
        if (!player.mayUseItemAt(pos, face, stack)) return;
        if (branch) {
            plantBranch(server, pos, face, player, stack);
        } else if (bury) {
            PlantEntity soil = plant(server, pos);
            if (soil != null) bury(server, soil, player, stack);
        } else if (pick) {
            PlantEntity plant = plant(server, pos);
            if (plant == null) return;
            ItemStack result = plant.harvest(server, !bare, false);
            if (result.isEmpty()) return;
            Block.popResource(server, pos, result);
            if (!bare) stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(event.getHand()));
            else if (!player.isHolding(Items.SHEARS)) player.hurt(level.damageSources().cactus(), 1.0F);
        } else {
            Shrine.use(user, pos);
        }
    }

    static boolean plantBranch(ServerLevel level, BlockPos pos, Direction face, Player player, ItemStack branch) {
        BlockState base = level.getBlockState(pos);
        if (!branch.is(Content.item("rokakaka_branch"))) return false;
        if (base.is(Content.block(EMPTY_POT))) {
            if (!level.setBlockAndUpdate(pos, Content.block(POT).defaultBlockState())) return false;
            PlantEntity pot = plant(level, pos);
            if (pot != null) pot.refresh(level);
        } else {
            if (!face.getAxis().isHorizontal() || !validLog(base) || !leavesAbove(level, pos)) return false;
            BlockPos target = pos.relative(face);
            if (!level.hasChunkAt(target) || !level.isEmptyBlock(target) || !level.mayInteract(player, target)
                    || !player.mayUseItemAt(target, face, branch)) return false;
            ItemStack tape = player.getOffhandItem();
            if (!tape.is(Content.item("grafting_tape"))) {
                tape = player.getInventory().items.stream().filter(s -> s.is(Content.item("grafting_tape")))
                        .findFirst().orElse(ItemStack.EMPTY);
            }
            if (tape.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.rotp_rokakaka.graft.tape"), true);
                return false;
            }
            BlockState graft = Content.block(GRAFT).defaultBlockState().setValue(FACING, face);
            if (!level.isUnobstructed(graft, target, net.minecraft.world.phys.shapes.CollisionContext.empty())
                    || !level.setBlockAndUpdate(target, graft)) return false;
            PlantEntity plant = plant(level, target);
            if (plant == null) return false;
            // The complete blessed patch is in its structure's start chunk.
            Long site = level.dimension() == Level.OVERWORLD ? level.getPoiManager()
                    .findClosest(type -> type.is(BLESSING), target, 16, PoiManager.Occupancy.ANY)
                    .map(p -> ChunkPos.asLong(p)).orElse(null) : null;
            plant.graft(level, site);
            tape.consume(1, player);
        }
        branch.consume(1, player);
        return true;
    }

    private static boolean leavesAbove(ServerLevel level, BlockPos pos) {
        for (int height = 1; pos.getY() + height < level.getMaxBuildHeight(); height++) {
            BlockState above = level.getBlockState(pos.above(height));
            if (above.is(BlockTags.LEAVES)) return true;
            if (!validLog(above)) return false;
        }
        return false;
    }

    static boolean buriable(ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        return stack.is(FRUIT) && food != null && food.effects().isEmpty()
                && !BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(RokakakaAddon.MOD_ID)
                && !stack.is(Items.GOLDEN_APPLE) && !stack.is(Items.ENCHANTED_GOLDEN_APPLE) && !stack.is(Items.CHORUS_FRUIT);
    }

    static boolean bury(ServerLevel server, PlantEntity soil, Player player, ItemStack held) {
        if (!soil.getBlockState().is(Content.block(BURIAL)) || !blessed(soil.getBlockState())) return false;
        if (held.isEmpty()) {
            if (soil.burialDeadline <= 0 || soil.burialDeadline > server.getGameTime()
                    || !buriable(soil.first) || !buriable(soil.second)) return false;
            FoodProperties a = soil.first.get(DataComponents.FOOD), b = soil.second.get(DataComponents.FOOD);
            int nutrition = (int) (((long) a.nutrition() + b.nutrition()) / 2L);
            float saturation = (float) Math.floor((a.saturation() + b.saturation()) / 2.0);
            ItemStack citrus = new ItemStack(Content.item("fused_citrus"), 2);
            citrus.set(DataComponents.FOOD, new FoodProperties(nutrition, saturation, false, 1.6F, Optional.empty(), List.of()));
            soil.first = soil.second = ItemStack.EMPTY;
            soil.burialDeadline = 0;
            soil.setChanged();
            Block.popResource(server, soil.getBlockPos(), citrus);
            return true;
        }
        if (!buriable(held) || !soil.second.isEmpty() || soil.first.is(held.getItem())) return false;
        if (soil.first.isEmpty()) soil.first = held.copyWithCount(1);
        else {
            soil.second = held.copyWithCount(1);
            soil.burialDeadline = server.getGameTime() + 12_000L;
        }
        held.consume(1, player);
        soil.setChanged();
        return true;
    }

    private static Component time(long deadline, long now) {
        return deadline <= now ? Component.translatable(LOUPE + "ready")
                : Component.translatable(LOUPE + "seconds", (deadline - now + 19) / 20);
    }

    static Component appraise(ServerLevel level, BlockPos pos) {
        PlantEntity plant = plant(level, pos);
        if (plant != null) plant.refresh(level);
        BlockState state = level.getBlockState(pos);
        long now = level.getGameTime();
        if (state.hasProperty(BLESSED)) {
            Component blessing = Component.translatable(LOUPE + (blessed(state) ? "blessed" : "ordinary"));
            if (plant == null) return blessing;
            int count = plant.first.isEmpty() ? 0 : plant.second.isEmpty() ? 1 : 2;
            return Component.translatable(LOUPE + "burial", blessing, count,
                    count == 2 ? time(plant.burialDeadline, now) : Component.translatable(LOUPE + "waiting"));
        }
        if (plant == null) return Component.translatable(LOUPE + "empty");
        if (state.hasProperty(FRUITS)) return Component.translatable(LOUPE + "tree", state.getValue(FRUITS),
                time(plant.nextFruitGameTime, now), time(plant.nextBranchGameTime, now));
        if (state.is(Content.block(GRAFT))) {
            if (state.getValue(STATE) == Stage.WITHERED) return Component.translatable(LOUPE + "withered");
            if (plant.nearRipe(now)) {
                long seconds = (plant.harvestDeadlineGameTime - now + 19) / 20;
                String countdown = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                return Component.translatable(LOUPE + "near_ripe", countdown);
            }
            return Component.translatable(LOUPE + "graft", Component.translatable(LOUPE + (plant.mutated ? "blessed" : "ordinary")),
                    plant.remainingFruits, time(plant.harvestDeadlineGameTime, now));
        }
        if (state.is(Content.block(POT))) return Component.translatable(LOUPE + "pot", time(plant.nextFruitGameTime, now));
        return Component.translatable(LOUPE + "sapling", time(plant.harvestDeadlineGameTime, now));
    }

    private static void impact(ProjectileImpactEvent event) {
        Projectile bubble = event.getProjectile();
        if (!(event.getRayTraceResult() instanceof BlockHitResult hit) || !(bubble.level() instanceof ServerLevel level)
                || !BUBBLE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(bubble.getType()))) return;
        BlockPos pos = hit.getBlockPos();
        CompoundTag data = bubble.getPersistentData();
        if (data.contains(SNIPPED)) {
            if (data.getLong(SNIPPED) == pos.asLong()) event.setCanceled(true);
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.hasProperty(FRUITS) && !state.is(Content.block(GRAFT))) return;
        if (bubble.saveWithoutId(new CompoundTag()).getInt("Kind") != 3) return;
        PlantEntity plant = plant(level, pos);
        if (plant == null) return;
        ItemStack item = plant.harvest(level, false, true);
        if (item.isEmpty()) return;
        data.putLong(SNIPPED, pos.asLong());
        event.setCanceled(true);
        Vec3 at = hit.getLocation();
        level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, item));
    }
}
