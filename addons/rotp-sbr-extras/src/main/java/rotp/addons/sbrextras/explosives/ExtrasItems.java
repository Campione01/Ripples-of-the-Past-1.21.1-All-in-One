package rotp.addons.sbrextras.explosives;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.explosives.ExtrasComponents.Detonative;

public final class ExtrasItems {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ExtrasAddon.MOD_ID);
    public static final DeferredItem<Item> EXPLOSIVE = ITEMS.register("explosive", ThrowableItem::new);
    public static final DeferredItem<Item> KAMIKAZE_BELT = ITEMS.register("kamikaze_belt", BeltItem::new);
    public static final DeferredItem<Item> DETONATOR = ITEMS.register("detonator", DetonatorItem::new);

    private ExtrasItems() {}

    public static List<ItemStack> tabStacks(FeatureState state) {
        return state != null && state.allowsNew(Feature.EXPLOSIVES)
                ? List.of(EXPLOSIVE.toStack(), KAMIKAZE_BELT.toStack(), DETONATOR.toStack())
                : List.of();
    }

    private static final class BeltItem extends Item implements Equipable {
        BeltItem() {
            super(new Properties().stacksTo(1).component(ExtrasComponents.ITEM_DETONATIVE.get(),
                    new Detonative(Optional.empty(), 3.0F)));
        }

        @Override
        public boolean onEntityItemUpdate(ItemStack stack, ItemEntity drop) {
            // Search from the loose belt instead of scanning for items on every mob's AI tick.
            Level level = drop.level();
            if (level.isClientSide() || drop.hasPickUpDelay()) return false;
            for (Mob mob : level.getEntitiesOfClass(Mob.class, drop.getBoundingBox().inflate(1, 0, 1))) {
                if (!mob.isAlive() || !mob.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                        || ScaryMountBridge.dinosaurType(mob) || !mob.wantsToPickUp(stack)
                        || !EventHooks.canEntityGrief(level, mob)) continue;
                mob.setItemSlot(EquipmentSlot.CHEST, stack.copyWithCount(1));
                mob.setGuaranteedDrop(EquipmentSlot.CHEST);
                // As vanilla pickup does: a mob wearing someone's belt no longer despawns with it.
                mob.setPersistenceRequired();
                mob.take(drop, 1);
                mob.onItemPickup(drop);
                stack.shrink(1);
                break;
            }
            return false;
        }

        @Override
        public EquipmentSlot getEquipmentSlot() {
            return EquipmentSlot.CHEST;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            return swapWithEquipmentSlot(this, level, player, hand);
        }
    }

    private static final class ThrowableItem extends Item implements ProjectileItem {
        ThrowableItem() {
            super(new Properties().stacksTo(16));
            DispenserBlock.registerProjectileBehavior(this);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!player.getAbilities().instabuild
                    && !player.getInventory().contains(item -> item.getItem() instanceof FlintAndSteelItem)) {
                return InteractionResultHolder.fail(stack);
            }
            if (!level.isClientSide()) {
                int count = player.isShiftKeyDown() ? 1 : Math.min(8, stack.getCount());
                for (int i = 0; i < count; ++i) {
                    var projectile = new ExplosiveEntity(level, player, stack, 90 - (8 * count + i));
                    projectile.shootFromRotation(player, 1.0F, 1.2F * count);
                    level.addFreshEntity(projectile);
                }
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TNT_PRIMED,
                        SoundSource.PLAYERS, 0.9F + player.getRandom().nextFloat() * 0.2F,
                        0.9F * count + player.getRandom().nextFloat() * 0.2F);
                stack.consume(count, player);
                if (count > 1) player.getCooldowns().addCooldown(this, (count - 1) * 10);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }

        @Override
        public Projectile asProjectile(Level level, Position pos, ItemStack stack, Direction direction) {
            var projectile = new ExplosiveEntity(level, null, stack, 90);
            projectile.setPos(pos.x(), pos.y(), pos.z());
            return projectile;
        }
    }
}
