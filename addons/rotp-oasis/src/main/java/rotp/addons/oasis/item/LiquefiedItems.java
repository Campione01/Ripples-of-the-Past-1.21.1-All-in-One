package rotp.addons.oasis.item;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Unit;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.addons.oasis.ground.SoftGround;
import rotp.core.api.stand.StandProofItems;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

/** Things a wearer has liquefied, wherever they are: a weapon is weak and wears out, a block that is laid is soft ground. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class LiquefiedItems {
    /** What one press does with what a wearer holds. {@link #NO_ROOM}: nothing, for want of a place for what it splits off. */
    public enum Use { LIQUEFY, UNDO, UNDO_ALL, NO_ROOM, NOTHING }

    private static final String TOOLTIP = "rotp_oasis.tooltip.liquefied";

    /** A liquefied block on its way out of somebody's hand. */
    private record Laying(ServerPlayer player, Item item, long gameTime) {}

    @Nullable private static Laying laying;
    /** Whose bag is being undone, one kind of thing in each tick. */
    private static final Set<ServerPlayer> UNDOING = Collections.newSetFromMap(new WeakHashMap<>());
    /** When a weapon last wore for its liquefaction: a sweep hurts several in one blow. */
    private static final Map<LivingEntity, Long> WORN_AT = new WeakHashMap<>();

    private LiquefiedItems() {}

    public static boolean isLiquefied(ItemStack stack) {
        return stack.has(OasisAddon.LIQUEFIED);
    }

    /** What the wearer holds: in the main hand, or with that one empty in the other. */
    private static ItemStack held(Player wearer) {
        ItemStack main = wearer.getMainHandItem();
        return main.isEmpty() ? wearer.getOffhandItem() : main;
    }

    /** Things proof against Stands stay as they are, and so do blocks that no ground of Oasis can be made of. */
    private static boolean canBeLiquefied(ItemStack stack) {
        return !StandProofItems.isProtected(stack)
                && !(stack.getItem() instanceof BlockItem block && block.getBlock().defaultBlockState().is(SoftGround.UNSOFTENABLE));
    }

    /** What a press would do now. A client does not know of blocks laid far away and says {@link Use#UNDO_ALL} for all empty hands. */
    public static Use useOf(Player wearer) {
        ItemStack held = held(wearer);
        if (held.isEmpty()) {
            return !(wearer.level() instanceof ServerLevel level) || nextLiquefied(wearer) != null || SoftBlocks.hasAny(level, wearer.getUUID())
                    ? Use.UNDO_ALL : Use.NOTHING;
        }
        if (isLiquefied(held)) {
            return Use.UNDO;
        }
        if (!canBeLiquefied(held)) {
            return Use.NOTHING;
        }
        return held.getCount() <= OasisSpec.LIQUEFY_ITEMS || hasRoomForSome(wearer.getInventory(), held) ? Use.LIQUEFY : Use.NO_ROOM;
    }

    /** Whether all that is split off this stack finds a place, among its kind or in an empty slot. */
    private static boolean hasRoomForSome(Inventory bag, ItemStack held) {
        if (bag.getFreeSlot() >= 0) {
            return true;
        }
        ItemStack some = held.copyWithCount(OasisSpec.LIQUEFY_ITEMS);
        some.set(OasisAddon.LIQUEFIED, Unit.INSTANCE);
        int room = 0;
        // The other hand last: the game fills up a stack there too.
        for (int slot = 0; slot <= bag.items.size(); slot++) {
            ItemStack there = bag.getItem(slot < bag.items.size() ? slot : Inventory.SLOT_OFFHAND);
            if (ItemStack.isSameItemSameComponents(some, there)) {
                room += Math.max(0, bag.getMaxStackSize(there) - there.getCount());
            }
        }
        return room >= some.getCount();
    }

    /**
     * Server: does what {@link #useOf} says.
     *
     * @return what was done; {@link Use#NOTHING} while a chest or another menu is open, for then the core books what
     *         changes in the bag as put in there
     */
    public static Use use(ServerPlayer wearer) {
        if (wearer.containerMenu != wearer.inventoryMenu) {
            return Use.NOTHING;
        }
        Use use = useOf(wearer);
        switch (use) {
            case LIQUEFY -> liquefy(wearer, held(wearer));
            case UNDO -> held(wearer).remove(OasisAddon.LIQUEFIED);
            case UNDO_ALL -> {
                SoftBlocks.undoAll(wearer.serverLevel(), wearer.getUUID());
                UNDOING.add(wearer);
            }
            case NO_ROOM, NOTHING -> {}
        }
        return use;
    }

    // There is room for all that is split off, or it would not have come to this.
    private static void liquefy(ServerPlayer wearer, ItemStack held) {
        ItemStack some = held.getCount() > OasisSpec.LIQUEFY_ITEMS ? held.split(OasisSpec.LIQUEFY_ITEMS) : held;
        some.set(OasisAddon.LIQUEFIED, Unit.INSTANCE);
        if (some != held) {
            wearer.getInventory().add(some);
        }
    }

    @Nullable
    private static ItemStack nextLiquefied(Player wearer) {
        Inventory bag = wearer.getInventory();
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            if (isLiquefied(bag.getItem(slot))) {
                return bag.getItem(slot);
            }
        }
        return null;
    }

    // One kind in a tick: of two that change in the same one the core's list of who has what since when notes neither,
    // and a rewind would give both back to somebody who has passed them on.
    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (UNDOING.isEmpty() || !(event.getEntity() instanceof ServerPlayer wearer) || !UNDOING.contains(wearer)
                || wearer.containerMenu != wearer.inventoryMenu) {
            return;
        }
        ItemStack next = nextLiquefied(wearer);
        if (next == null) {
            UNDOING.remove(wearer);
            return;
        }
        ItemStack kind = next.copy();
        Inventory bag = wearer.getInventory();
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            if (ItemStack.isSameItemSameComponents(kind, bag.getItem(slot))) {
                bag.getItem(slot).remove(OasisAddon.LIQUEFIED);
            }
        }
    }

    // ---- laid as a block

    // The event of a laid block does not say what it was made of. This one comes right before it.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onUse(UseItemOnBlockEvent event) {
        if (event.getUsePhase() == UseItemOnBlockEvent.UsePhase.ITEM_AFTER_BLOCK && event.getPlayer() instanceof ServerPlayer player) {
            ItemStack stack = event.getItemStack();
            laying = isLiquefied(stack) && stack.getItem() instanceof BlockItem
                    ? new Laying(player, stack.getItem(), player.level().getGameTime()) : null;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLaid(BlockEvent.EntityPlaceEvent event) {
        Laying now = laying;
        if (now == null || event.getEntity() != now.player || !(event.getLevel() instanceof ServerLevel level)
                || level.getGameTime() != now.gameTime) {
            return;
        }
        laying = null;
        StandPower power = StandPower.get(now.player);
        if (power == null || power.getPowerType() != OasisAddon.OASIS.get()) {
            return;
        }
        List<BlockSnapshot> cells = event instanceof BlockEvent.EntityMultiPlaceEvent several
                ? several.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot());
        for (BlockSnapshot cell : cells) {
            if (level.getBlockState(cell.getPos()).getBlock().asItem() == now.item) {
                SoftBlocks.lay(level, cell.getPos(), now.player.getUUID());
            }
        }
    }

    // ---- used as a weapon

    // At the first, before any guard takes its share. A hit that the core passes on to a guarding Stand is cancelled by then
    // and comes here once, as the hit on that Stand.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!event.getEntity().level().isClientSide() && isByLiquefiedWeapon(event.getSource())) {
            event.setAmount(event.getAmount() * OasisSpec.LIQUEFIED_DAMAGE_FACTOR);
        }
    }

    private static boolean isByLiquefiedWeapon(DamageSource source) {
        // What a Stand passes on to its user has been halved already.
        return !(source instanceof StandLinkDamageSource) && switch (source.getDirectEntity()) {
            case AbstractArrow shot -> isLiquefied(shot.getPickupItemStackOrigin())
                    || shot.getWeaponItem() != null && isLiquefied(shot.getWeaponItem());
            case StandEntity stand -> StandWeaponProfiles.held(stand) instanceof StandWeaponProfiles.Held weapon
                    && isLiquefied(weapon.stack());
            case LivingEntity striker -> isBlow(source) && isLiquefied(striker.getMainHandItem());
            case null, default -> false;
        };
    }

    /** Whether somebody strikes with what is in their hand, and not by a power of theirs. */
    private static boolean isBlow(DamageSource source) {
        Entity direct = source.getDirectEntity();
        return direct != null && direct == source.getEntity() && (source.is(DamageTypeTags.IS_PLAYER_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO));
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (!(source.getDirectEntity() instanceof LivingEntity striker) || striker.level().isClientSide() || !isBlow(source)
                || !isLiquefied(striker.getMainHandItem())) {
            return;
        }
        long now = striker.level().getGameTime();
        Long before = WORN_AT.put(striker, now);
        if (before == null || before != now) {
            striker.getMainHandItem().hurtAndBreak(OasisSpec.LIQUEFIED_EXTRA_WEAR, striker, EquipmentSlot.MAINHAND);
        }
    }

    // ----

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        if (isLiquefied(event.getItemStack())) {
            // Right below the name, above the lines for whoever looks for ids.
            List<Component> lines = event.getToolTip();
            lines.add(Math.min(1, lines.size()), Component.translatable(TOOLTIP).withStyle(ChatFormatting.GOLD));
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        laying = null;
        UNDOING.clear();
        WORN_AT.clear();
    }
}
