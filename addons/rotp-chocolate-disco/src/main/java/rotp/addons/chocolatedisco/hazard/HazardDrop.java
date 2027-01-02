package rotp.addons.chocolatedisco.hazard;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.chocolatedisco.DiscoGrid;
import rotp.core.api.world.FinishedChunks;

/** Converts one held item into its physical payload at the grid's validated exit. */
public final class HazardDrop {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    static final DeferredHolder<EntityType<?>, EntityType<IronNail>> IRON_NAIL =
            ENTITIES.register("iron_nail", id -> EntityType.Builder.<IronNail>of(IronNail::new, MobCategory.MISC)
                    .sized(0.125F, 0.125F).clientTrackingRange(4).updateInterval(1).build(id.toString()));
    private static final TagKey<Item> PROJECTILES =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(MOD_ID, "warp_projectiles"));

    private HazardDrop() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        HazardOverwrites.registerAttachments(bus);
    }

    public static boolean canDrop(LivingEntity user) {
        return !HazardOverwrites.isSealed(user) && findHand(user) != null;
    }

    @Nullable
    private static InteractionHand findHand(LivingEntity user) {
        if (supported(user.getMainHandItem())) return InteractionHand.MAIN_HAND;
        return supported(user.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
    }

    public static ItemStack held(LivingEntity user) {
        InteractionHand hand = findHand(user);
        return hand == null ? ItemStack.EMPTY : user.getItemInHand(hand);
    }

    private static boolean supported(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.IRON_NUGGET) || stack.is(Items.TNT)
                || stack.is(Items.WATER_BUCKET) || stack.is(Items.LAVA_BUCKET)
                || stack.getItem() instanceof BlockItem block && block.getBlock() instanceof AnvilBlock
                || stack.getItem() instanceof ProjectileItem && stack.is(PROJECTILES));
    }

    public static boolean drop(ServerLevel level, LivingEntity user, Vec3 aboveCell) {
        InteractionHand hand = findHand(user);
        if (hand == null || user.level() != level || !user.isAlive() || HazardOverwrites.isSealed(user)) return false;
        if (!release(level, user, hand, aboveCell)) return false;
        user.swing(hand, true);
        return true;
    }

    private static boolean release(ServerLevel level, LivingEntity user, InteractionHand hand, Vec3 aboveCell) {
        BlockPos pos = BlockPos.containing(aboveCell);
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !FinishedChunks.areReady(level, pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) return false;

        ItemStack stack = user.getItemInHand(hand);
        if (stack.getItem() instanceof BucketItem bucket) {
            if (HazardOverwrites.suppressed(level, aboveCell)) return false;
            return pour(level, pos, user, hand, stack, bucket);
        }

        List<? extends Entity> payload;
        if (stack.is(Items.IRON_NUGGET)) {
            var nails = List.of(nail(level, user, aboveCell.add(-0.18, 0, -0.10)),
                    nail(level, user, aboveCell.add(0.18, 0, -0.10)),
                    nail(level, user, aboveCell.add(0, 0, 0.20)));
            var volley = new NailVolley(UUID.randomUUID(), nails.stream().map(Entity::getUUID).toList());
            double spread = HazardOverwrites.spread(level, user);
            for (var nail : nails) {
                nail.bind(volley);
                if (spread >= 0) {
                    Vec3 offset = nail.position().subtract(aboveCell).normalize().scale(spread);
                    nail.setPos(aboveCell.add(offset));
                }
            }
            payload = nails;
        } else if (stack.is(Items.TNT)) {
            if (!mayPlace(level, user, pos, stack)) return false;
            PrimedTnt tnt = new PrimedTnt(level, aboveCell.x, aboveCell.y, aboveCell.z, user);
            tnt.setDeltaMovement(0, -0.2, 0);
            payload = List.of(tnt);
        } else if (stack.getItem() instanceof BlockItem block) {
            if (HazardOverwrites.suppressed(level, aboveCell) || !mayPlace(level, user, pos, stack)) return false;
            payload = List.of(anvil(level, aboveCell, block));
        } else {
            ProjectileItem item = (ProjectileItem) stack.getItem();
            Projectile projectile = item.asProjectile(level, aboveCell, stack.copyWithCount(1), Direction.DOWN);
            projectile.setOwner(user);
            projectile.setPos(aboveCell);
            projectile.shoot(0, -1, 0, 1.2F, 0);
            if (projectile instanceof AbstractArrow arrow && user.hasInfiniteMaterials()) {
                arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            }
            payload = List.of(projectile);
        }

        for (Entity entity : payload) {
            if (entity.getBoundingBox().maxY > level.getMaxBuildHeight()
                    || !level.noBlockCollision(entity, entity.getBoundingBox())) return false;
        }
        for (Entity entity : payload) {
            entity.setOldPosAndRot();
            DiscoGrid.markLaunched(entity, user);
            if (!level.addFreshEntity(entity)) {
                // A cancelled join must not leave a partial burst or charge for the missing nails.
                for (Entity added : payload) {
                    if (added == entity) break;
                    added.discard();
                }
                return false;
            }
        }
        stack.consume(1, user);
        return true;
    }

    private static IronNail nail(ServerLevel level, LivingEntity user, Vec3 exit) {
        IronNail nail = new IronNail(IRON_NAIL.get(), level);
        nail.setOwner(user);
        nail.setPos(exit);
        nail.shoot(0, -1, 0, 1.8F, 0);
        return nail;
    }

    private static FallingBlockEntity anvil(ServerLevel level, Vec3 exit, BlockItem item) {
        // FallingBlockEntity.fall clears a real source block. This anvil came from a hand.
        FallingBlockEntity falling = new FallingBlockEntity(EntityType.FALLING_BLOCK, level);
        falling.setPos(exit);
        CompoundTag data = falling.saveWithoutId(new CompoundTag());
        data.put("BlockState", NbtUtils.writeBlockState(item.getBlock().defaultBlockState()));
        falling.load(data);
        falling.blocksBuilding = true;
        falling.setStartPos(falling.blockPosition());
        falling.setHurtsEntities(2.0F, 40);
        falling.setDeltaMovement(0, -0.2, 0);
        return falling;
    }

    private static boolean mayPlace(ServerLevel level, LivingEntity user, BlockPos pos, ItemStack stack) {
        return user instanceof Player player
                ? level.mayInteract(player, pos) && player.mayUseItemAt(pos, Direction.UP, stack)
                : EventHooks.canEntityGrief(level, user);
    }

    private static boolean pour(ServerLevel level, BlockPos pos, LivingEntity user,
            InteractionHand hand, ItemStack stack, BucketItem bucket) {
        Player player = user instanceof Player holder ? holder : null;
        if (!mayPlace(level, user, pos, stack) || !level.isEmptyBlock(pos)
                || EventHooks.onBlockPlace(user, BlockSnapshot.create(level.dimension(), level, pos), Direction.UP)
                || !bucket.emptyContents(player, level, pos, null, stack)) return false;
        if (!user.hasInfiniteMaterials()) {
            ItemStack empty = new ItemStack(Items.BUCKET);
            if (player != null) {
                user.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, empty));
            } else if (stack.getCount() == 1) {
                user.setItemInHand(hand, empty);
            } else {
                stack.shrink(1);
                user.spawnAtLocation(empty);
            }
        }
        return true;
    }
}
