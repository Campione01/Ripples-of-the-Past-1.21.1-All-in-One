package rotp.addons.bnrwk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.addons.bnrwk.network.UseKeyTracker;
import rotp.core.api.stand.StandNullificationEvent;

/** The donor's BnrwkEvents: pins that ride an item move into it when it is picked up and out of it when it is in the world again. */
@EventBusSubscriber(modid = BnrwkAddon.MOD_ID)
public final class BnrwkEvents {
    public static final int OVERDUE_GRACE_TICKS = 40;

    private record PendingPlace(ListTag pins, long time, Direction face, InteractionHand hand) {}

    private record Placed(ServerLevel level, BlockPos pos, BlockState state, PendingPlace pending, UUID player, ListTag pins) {}

    private static final Map<UUID, PendingPlace> PENDING_PLACE = new HashMap<>();
    private static final List<Placed> PLACED = new ArrayList<>();

    private BnrwkEvents() {}

    @SubscribeEvent
    public static void onStandNullification(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        if (!event.isContact()) {
            for (Placed placed : PLACED) {
                if (placed.level() == level && event.isInRange(placed.pos())) {
                    disarmForeignPins(event, placed.pins());
                }
            }
        }
        List<ClockBombEntity> disarmed = new ArrayList<>();
        // An attached pin may still be at its carrier's previous position when the event is posted.
        for (Entity entity : level.getAllEntities()) {
            if (!entity.isAlive()) {
                continue;
            }
            if (entity instanceof ClockBombEntity pin && isForeignOwner(event, pin.getOwnerUUID())) {
                UUID targetId = pin.getTargetUUID();
                Entity target = pin.getState() == ClockBombEntity.STATE_ATTACHED && targetId != null
                        ? level.getEntity(targetId) : null;
                Entity affected = target != null && target.isAlive() ? target : pin;
                if (!BombUtil.isProtectedCarrier(affected) && affectsCarrier(event, affected)) {
                    disarmed.add(pin);
                }
            }
            else if (entity instanceof Player player && affectsCarrier(event, player)) {
                disarmInventory(event, player);
            }
            else if (entity instanceof LivingEntity living && affectsCarrier(event, living)) {
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack stack = living.getItemBySlot(slot);
                    ListTag kept = disarmablePins(stack);
                    if (kept != null && disarmForeignPins(event, kept)) ArmedItems.setPins(stack, kept);
                }
            }
            else if (entity instanceof ItemEntity drop && affectsCarrier(event, drop)) {
                ItemStack stack = drop.getItem();
                ListTag kept = disarmablePins(stack);
                if (kept != null && disarmForeignPins(event, kept)) {
                    ItemStack copy = stack.copy();
                    ArmedItems.setPins(copy, kept);
                    drop.setItem(copy);
                }
            }
        }
        for (ClockBombEntity pin : disarmed) {
            if (pin.pause() != null) pin.pause().finish(level.getServer());
            pin.discard();
        }
    }

    private static void disarmInventory(StandNullificationEvent event, Player player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            ListTag before = disarmablePins(stack);
            if (before == null) {
                continue;
            }
            ListTag kept = before.copy();
            if (disarmForeignPins(event, kept)) {
                updatePlacementSource(PENDING_PLACE.get(player.getUUID()), player, stack, before, kept);
                for (Placed placed : PLACED) {
                    if (placed.level() == player.level() && placed.player().equals(player.getUUID())) {
                        updatePlacementSource(placed.pending(), player, stack, before, kept);
                    }
                }
                ArmedItems.setPins(stack, kept);
                inventory.setChanged();
            }
        }
    }

    private static void updatePlacementSource(@Nullable PendingPlace pending, Player player, ItemStack stack,
            ListTag before, ListTag kept) {
        // A creative placement still clears the exact pin list left in its hand when it commits.
        if (pending != null && stack == player.getItemInHand(pending.hand()) && before.equals(pending.pins())) {
            pending.pins().clear();
            pending.pins().addAll(kept.copy());
        }
    }

    private static boolean affectsCarrier(StandNullificationEvent event, Entity carrier) {
        return (!event.isContact() || event.getContactBodies().contains(carrier)) && event.isInRange(carrier);
    }

    private static boolean isForeignOwner(StandNullificationEvent event, @Nullable UUID owner) {
        return owner != null && !event.isCaster(owner);
    }

    @Nullable
    private static ListTag disarmablePins(ItemStack stack) {
        return stack.isEmpty() || BombUtil.isProtected(stack) ? null : ArmedItems.getPins(stack);
    }

    private static boolean disarmForeignPins(StandNullificationEvent event, ListTag pins) {
        boolean changed = false;
        for (int slot = pins.size() - 1; slot >= 0; slot--) {
            CompoundTag pin = pins.getCompound(slot);
            if (pin.hasUUID("Owner") && isForeignOwner(event, pin.getUUID("Owner"))) {
                PinPause.consumed(event.getLevel().getServer(), pin);
                pins.remove(slot);
                changed = true;
            }
        }
        return changed;
    }

    // Pre runs before Inventory.add and fires during the pickup delay too, which the 1.16 event did not
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPickup(ItemEntityPickupEvent.Pre event) {
        ItemEntity itemEntity = event.getItemEntity();
        if (itemEntity.level().isClientSide() || BombUtil.isProtectedCarrier(itemEntity)
                || event.canPickup() == TriState.FALSE
                || event.canPickup() != TriState.TRUE && itemEntity.hasPickUpDelay()) {
            return;
        }
        List<ClockBombEntity> pins = itemEntity.level().getEntitiesOfClass(ClockBombEntity.class,
                itemEntity.getBoundingBox().inflate(1.5), p -> !p.isSmall() && p.isAttachedTo(itemEntity));
        if (pins.isEmpty()) {
            return;
        }
        ItemStack stack = itemEntity.getItem();
        // Without a slot of its own the item would merge into a plain stack and leave its pins behind.
        if (stack.getCount() != 1 || event.getPlayer().getInventory().getFreeSlot() < 0) {
            event.setCanPickup(TriState.FALSE);
        }
        else {
            ListTag stored = ArmedItems.getPins(stack);
            if (stored == null) {
                stored = new ListTag();
            }
            for (ClockBombEntity pin : pins) {
                stored.add(pin.writeStored());
                if (pin.pause() != null) {
                    pin.pause().track(event.getPlayer(), "slot/" + event.getPlayer().getInventory().getFreeSlot());
                }
                pin.discard();
            }
            ArmedItems.setPins(stack, stored);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        Inventory inv = player.getInventory();
        boolean rmb = UseKeyTracker.isDown(player);
        long now = player.level().getGameTime();
        for (int i = 0; i < inv.items.size(); i++) {
            tickStack(player, inv.items.get(i), rmb && i == inv.selected, now, i);
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            tickStack(player, inv.offhand.get(i), rmb, now, Inventory.SLOT_OFFHAND + i);
        }
        for (int i = 0; i < inv.armor.size(); i++) {
            tickStack(player, inv.armor.get(i), false, now, inv.items.size() + i);
        }
    }

    static void tickStack(LivingEntity carrier, ItemStack stack, boolean holdIt, long now) {
        tickStack(carrier, stack, holdIt, now, -1);
    }

    private static void tickStack(LivingEntity carrier, ItemStack stack, boolean holdIt, long now, int slot) {
        if (stack.isEmpty() || BombUtil.isProtected(stack)) {
            return;
        }
        ListTag list = ArmedItems.getPins(stack);
        if (list == null) {
            return;
        }
        ListTag before = list.copy();
        boolean explode = false;
        boolean[] due = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) {
            CompoundTag pin = list.getCompound(i);
            PinPause pause = PinPause.read(pin);
            if (pause != null) {
                if (now < pause.until()) {
                    if (slot >= 0) pause.track(carrier, carrier instanceof Player
                            ? "slot/" + slot : EquipmentSlot.values()[slot].getName());
                    if (holdIt) pin.putInt(BombUtil.HELD_FUSE_TAG, pause.left());
                    else pin.remove(BombUtil.HELD_FUSE_TAG);
                    continue;
                }
                pause.resume(pin, now);
                pause.finish(carrier.level().getServer());
            }
            boolean frozen = pin.contains(BombUtil.HELD_FUSE_TAG);
            if (holdIt && !frozen) {
                pin.putInt(BombUtil.HELD_FUSE_TAG, (int) Math.max(1L, pin.getLong("Detonate") - now));
                pin.remove("Detonate");
            }
            else if (!holdIt && frozen) {
                pin.putLong("Detonate", now + pin.getInt(BombUtil.HELD_FUSE_TAG));
                pin.remove(BombUtil.HELD_FUSE_TAG);
            }
            if (!pin.contains(BombUtil.HELD_FUSE_TAG)) {
                long detonate = pin.getLong("Detonate");
                if (now - detonate > 5L) {
                    detonate = now + OVERDUE_GRACE_TICKS;
                    pin.putLong("Detonate", detonate);
                }
                if (now >= detonate) {
                    explode = true;
                    due[i] = true;
                }
            }
        }
        if (explode && carrier.level() instanceof ServerLevel level) {
            Vec3 at = carrier.position().add(0, carrier.getBbHeight() * 0.6, 0);
            // A lethal blast must not drop the same armed item again.
            stack.shrink(stack.getCount());
            for (int i = 0; i < list.size(); i++) {
                CompoundTag pin = list.getCompound(i);
                if (!due[i]) {
                    // Like a pin whose carrier is gone, one not yet due stays where the item was, on its own clock.
                    ClockBombEntity loose = new ClockBombEntity(level);
                    loose.readStored(pin, now);
                    loose.stickAt(at, Direction.UP);
                    if (level.addFreshEntity(loose) && loose.pause() != null) loose.pause().track(loose, "live");
                    continue;
                }
                PinPause.consumed(level.getServer(), pin);
                LivingEntity owner = null;
                if (pin.hasUUID("Owner") && level.getEntity(pin.getUUID("Owner")) instanceof LivingEntity living) {
                    owner = living;
                }
                BombUtil.detonate(level, at, pin.getFloat("Radius"), pin.getFloat("Damage"), owner, null, false);
            }
        }
        else if (!list.equals(before)) {
            ArmedItems.setPins(stack, list);
        }
    }

    /**
     * 1.16 rearmed on ItemTossEvent and LivingDropsEvent, which both run before the drop is certain to exist. An armed
     * stack lying in the world rearms on its own first tick instead: tosses, death drops and refused pickups alike.
     */
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        if (entity.level().isClientSide()) return;
        if (entity instanceof ItemEntity itemEntity) {
            rearm(itemEntity);
        } else if (entity instanceof LivingEntity living && !(living instanceof Player)) {
            long now = living.level().getGameTime();
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack stack = living.getItemBySlot(slot);
                if (ArmedItems.isArmed(stack)) tickStack(living, stack, false, now, slot.ordinal());
            }
        }
    }

    static void rearm(ItemEntity itemEntity) {
        ItemStack stack = itemEntity.getItem();
        if (BombUtil.isProtected(stack)) {
            return;
        }
        ListTag stored = ArmedItems.getPins(stack);
        if (stored == null) {
            return;
        }
        long now = itemEntity.level().getGameTime();
        ListTag kept = new ListTag();
        for (int i = 0; i < stored.size(); i++) {
            ClockBombEntity pin = new ClockBombEntity(itemEntity.level());
            pin.readStored(stored.getCompound(i), now);
            pin.attachTo(itemEntity, itemEntity.position().add(0, itemEntity.getBbHeight() * 0.5, 0), Direction.UP, false);
            if (!itemEntity.level().addFreshEntity(pin)) {
                kept.add(stored.getCompound(i));
            } else if (pin.pause() != null) {
                pin.pause().track(pin, "live");
            }
        }
        ItemStack copy = stack.copy();
        ArmedItems.setPins(copy, kept);
        itemEntity.setItem(copy);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        // Any later use, the other hand's too, ends an armed use that placed nothing.
        PENDING_PLACE.remove(event.getEntity().getUUID());
        ItemStack stack = event.getItemStack();
        if (stack.getItem() instanceof BlockItem && !BombUtil.isProtected(stack)) {
            ListTag pins = ArmedItems.getPins(stack);
            if (pins != null) {
                PENDING_PLACE.put(event.getEntity().getUUID(),
                        new PendingPlace(pins, event.getLevel().getGameTime(), event.getFace(), event.getHand()));
            }
        }
    }

    // Still before CommonHooks.onPlaceItemIntoWorld commits or rolls back: the pins come out only once the block stands
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player player)) {
            return;
        }
        PendingPlace pending = PENDING_PLACE.remove(player.getUUID());
        if (pending != null && level.getGameTime() - pending.time() <= 1L) {
            PLACED.add(new Placed(level, event.getPos().immutable(), event.getPlacedBlock(), pending, player.getUUID(),
                    pending.pins().copy()));
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        PinPause.prune(event.getServer());
        long now = event.getServer().overworld().getGameTime();
        PENDING_PLACE.values().removeIf(pending -> now - pending.time() > 1L);
        if (PLACED.isEmpty()) {
            return;
        }
        List<Placed> placed = new ArrayList<>(PLACED);
        PLACED.clear();
        for (Placed p : placed) {
            commitPlaced(p);
        }
    }

    static boolean pendingPlacement(UUID player) {
        return PENDING_PLACE.containsKey(player);
    }

    private static void commitPlaced(Placed p) {
        if (p.level().getBlockState(p.pos()) != p.state()) {
            return;
        }
        if (p.level().getPlayerByUUID(p.player()) instanceof Player player) {
            // a creative placement keeps the stack, and with it the records: the donor cleared them
            ItemStack inHand = player.getItemInHand(p.pending().hand());
            ListTag left = ArmedItems.getPins(inHand);
            if (left != null && left.equals(p.pending().pins()) && !BombUtil.isProtected(inHand)) {
                ArmedItems.setPins(inHand, null);
            }
        }
        Direction face = p.pending().face() != null ? p.pending().face() : Direction.UP;
        Vec3 at = Vec3.atCenterOf(p.pos()).add(face.getStepX() * 0.54, face.getStepY() * 0.54, face.getStepZ() * 0.54);
        long now = p.level().getGameTime();
        ListTag pins = p.pins();
        for (int i = 0; i < pins.size(); i++) {
            ClockBombEntity pin = new ClockBombEntity(p.level());
            pin.readStored(pins.getCompound(i), now);
            pin.stickAt(at, face);
            if (p.level().addFreshEntity(pin) && pin.pause() != null) pin.pause().track(pin, "live");
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING_PLACE.clear();
        PLACED.clear();
    }
}
