package rotp.addons.inasilentway;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.itemtracking.ItemTracker;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.itemtracking.KnownItemState;
import rotp.core.util.functions.ItemUtil;
import rotp.core.util.objects_mc.ContainerSlotInput;

final class SoundTraps {
    static final String CONTEXT = "rotp_inasilentway:sound";
    private static final String ENTRIES = "marks";
    private static final int MAX_TRAPS = 6;
    private static final int HAND_COST = 15;
    private static final int INVENTORY_COST = 20;
    private static final int DETONATION_COST = 15;
    private static final ConditionCheck SHORT_BAR = ConditionCheck.createNegative("not_enough_stamina");

    private SoundTraps() {}

    private static CompoundTag entries(LivingEntity user) {
        CompoundTag root = user.getData(SoundBank.TRAPS);
        if (!root.contains(ENTRIES)) root.put(ENTRIES, new CompoundTag());
        return root.getCompound(ENTRIES);
    }

    static boolean active(LivingEntity user, SoundMark mark) {
        return user.hasData(SoundBank.TRAPS) && entries(user).contains(mark.getStringUUID());
    }

    static List<SoundMark> loaded(LivingEntity user) {
        List<SoundMark> result = new ArrayList<>();
        if (user.level() instanceof ServerLevel level && user.hasData(SoundBank.TRAPS)) {
            for (String id : entries(user).getAllKeys()) {
                if (level.getEntity(UUID.fromString(id)) instanceof SoundMark mark) result.add(mark);
            }
        }
        return result;
    }

    static SoundMark carrier(LivingEntity body) {
        if (body.level() instanceof ServerLevel level && body.getPersistentData().hasUUID(CONTEXT)
                && level.getEntity(body.getPersistentData().getUUID(CONTEXT)) instanceof SoundMark mark
                && mark.user() != null && active(mark.user(), mark)) return mark;
        return null;
    }

    private static boolean ready(LivingEntity user) {
        if (user == null || !(user.level() instanceof ServerLevel level)) return false;
        SoundBank bank = SoundBank.get(user);
        return bank.has(bank.selected()) && level.getGameTime() >= user.getData(SoundBank.TRAPS).getLong("next")
                && entries(user).size() < MAX_TRAPS;
    }

    // Placement and the sound itself debit the power directly. Only the remote press has ability cost factors.
    private static boolean canPay(StandPower power, int cost, float pressCost) {
        return power != null && (power.isStaminaInfinite() || power.getStamina() >= power.getStaminaCostShare(cost) + pressCost
                || ResolveModeEffect.getResolveEffectLvl(power.getUser()) >= 0);
    }

    static ConditionCheck checkImbue(LivingEntity user, boolean inventory) {
        return canPay(InASilentWayAddon.power(user), inventory ? INVENTORY_COST : HAND_COST, 0)
                ? ConditionCheck.POSITIVE : SHORT_BAR;
    }

    private static boolean place(LivingEntity user, SoundMark mark, Vec3 pos, int cost) {
        StandPower power = InASilentWayAddon.power(user);
        if (mark.tracker != null ? !canPay(power, cost, 0) : !StandAbilityStamina.canPay(power, cost)) return false;
        SoundBank bank = SoundBank.get(user);
        mark.arm(user, bank.selected());
        mark.setPos(pos);
        if (!user.level().addFreshEntity(mark)) return false;
        CompoundTag record = new CompoundTag();
        record.putLong("expires", mark.expires);
        if (mark.tracker != null) record.putUUID("item", mark.tracker);
        entries(user).put(mark.getStringUUID(), record);
        user.getData(SoundBank.TRAPS).putLong("next", user.level().getGameTime() + 30);
        if (power != null) {
            power.consumeStamina(cost);
            power.addExp(0.02F);
        }
        return true;
    }

    static boolean onBlock(LivingEntity user, BlockPos pos) {
        return onBlock(user, pos, Direction.UP);
    }

    static boolean onBlock(LivingEntity user, BlockPos pos, Direction face) {
        if (user == null) return false;
        // Continue stamping the same block during a flurry without smashing it on the next hit.
        if (SoundKind.selected(user) != SoundKind.NONE
                && loaded(user).stream().anyMatch(mark -> pos.equals(mark.block))) return true;
        if (!ready(user) || user.level().getBlockState(pos).isAir()) return false;
        SoundMark mark = new SoundMark(InASilentWayAddon.MARK.get(), user.level());
        mark.block = pos.immutable();
        mark.face = face;
        return place(user, mark, anchor(mark), 20);
    }

    private static Vec3 anchor(SoundMark mark) {
        var shape = mark.level().getBlockState(mark.block).getShape(mark.level(), mark.block);
        AABB bounds = shape.isEmpty() ? new AABB(mark.block) : shape.bounds().move(mark.block);
        Direction.Axis axis = mark.face.getAxis();
        double half = (bounds.max(axis) - bounds.min(axis)) * 0.5;
        // MarkRenderer centres a 0.46-wide letter 0.25 above the entity's feet.
        return bounds.getCenter().relative(mark.face, half + 0.25).subtract(0, 0.25, 0);
    }

    // A body keeps its one mark while the mark lasts, even when that mark's caster is away.
    private static boolean bound(LivingEntity body) {
        return body.level() instanceof ServerLevel level && body.getPersistentData().hasUUID(CONTEXT)
                && level.getEntity(body.getPersistentData().getUUID(CONTEXT)) instanceof SoundMark mark
                && mark.isAlive() && level.getGameTime() < mark.expires;
    }

    static boolean onBody(LivingEntity user, LivingEntity body) {
        if (!ready(user) || body == user || SoundKind.friendly(user, body) || bound(body)) return false;
        SoundMark mark = new SoundMark(InASilentWayAddon.MARK.get(), user.level());
        mark.body = body.getUUID();
        if (!place(user, mark, body.position().add(0, body.getBbHeight(), 0), 20)) return false;
        body.getPersistentData().putUUID(CONTEXT, mark.getUUID());
        return true;
    }

    static boolean inventory(Player player, ContainerSlotInput input) {
        Slot slot = input.slotNum() >= 0 ? input.getSlot(player) : null;
        if (slot == null || !slot.mayPickup(player) || !ready(player) || !slot.hasItem()) return false;
        ItemStack stack = slot.getItem();
        // a result slot (crafting, trading, smelting) shows a product only taking it pays for
        if (!slot.mayPlace(stack)) return false;
        if (stack.getCount() == 1) {
            if (!imbue(player, player, stack, INVENTORY_COST)) return false;
        } else {
            ItemStack single = stack.copyWithCount(1);
            if (!imbue(player, player, single, INVENTORY_COST)) return false;
            stack.shrink(1);
            ItemUtil.giveItemTo(player, single, true);
        }
        slot.setChanged();
        player.containerMenu.broadcastChanges();
        return true;
    }

    static boolean offhand(LivingEntity user, StandEntity stand) {
        if (!ready(user)) return false;
        LivingEntity holder = stand != null && (!stand.getOffhandItem().isEmpty()
                || !stand.getMainHandItem().isEmpty()) ? stand : user;
        if (holder instanceof StandEntity body && (body.isHeldItemLocked(InteractionHand.MAIN_HAND)
                || body.isHeldItemLocked(InteractionHand.OFF_HAND))) return false;
        if (!holder.getOffhandItem().isEmpty()) return imbue(user, holder, holder.getOffhandItem(), HAND_COST);
        ItemStack main = holder.getMainHandItem();
        if (main.isEmpty()) return false;
        if (main.getCount() == 1 && InASilentWayAddon.HAS_ANUBIS && AnubisBond.inhabited(main)) {
            return imbue(user, holder, main, HAND_COST);
        }
        ItemStack single = main.copyWithCount(1);
        if (!imbue(user, holder, single, HAND_COST)) return false;
        main.shrink(1);
        holder.setItemInHand(InteractionHand.OFF_HAND, single);
        return true;
    }

    private static boolean imbue(LivingEntity user, LivingEntity holder, ItemStack stack, int cost) {
        ServerLevel level = (ServerLevel) user.level();
        if (stack.getCount() > 1) {
            ItemStack one = stack.copyWithCount(1);
            if (!imbue(user, holder, one, cost)) return false;
            stack.shrink(1);
            holder.setItemInHand(InteractionHand.OFF_HAND, one);
            ItemUtil.giveItemTo(user, stack, true);
            return true;
        }
        ItemTracker item = ItemTracking.getItemTracker(stack, level);
        boolean own = item == null;
        if (own) {
            item = ItemTracking.getItemTracking(level).startTracking(stack, level);
            item.context = CONTEXT;
            item.setTrackedByPlayer(user.getUUID());
            item.setAtEntity(stack, holder.getId(), level, KnownItemState.ENTITY_HAS_ITEM, null);
        } else if (findItem(level, item.trackerId) != null) return false;
        SoundMark mark = new SoundMark(InASilentWayAddon.MARK.get(), level);
        mark.tracker = item.trackerId;
        if (place(user, mark, holder.getEyePosition(), cost)) return true;
        if (own) stop(level, item.trackerId);
        return false;
    }

    static SoundMark findItem(ServerLevel level, UUID item) {
        if (item == null || !level.hasData(SoundBank.ITEM_MARKS)) return null;
        SoundMark mark = level.getData(SoundBank.ITEM_MARKS).get(item);
        if (mark == null || !mark.isAlive() || level.getGameTime() >= mark.expires) return null;
        LivingEntity user = mark.user();
        return user == null || active(user, mark) ? mark : null;
    }

    /** The core tracker stays in the old dimension. A carried stamped item and its mark go along with the owner. */
    static void follow(ServerPlayer user, ResourceKey<Level> from) {
        ServerLevel old = user.server.getLevel(from);
        ServerLevel level = user.serverLevel();
        if (old == null || old == level) return;
        for (String id : List.copyOf(entries(user).getAllKeys())) {
            CompoundTag entry = entries(user).getCompound(id);
            if (!entry.hasUUID("item") || !(old.getEntity(UUID.fromString(id)) instanceof SoundMark mark)) continue;
            UUID trackerId = entry.getUUID("item");
            ItemTracker item = ItemTracking.getItemTracker(trackerId, level);
            ItemStack stack = item == null ? null : ItemTracking.getItemWithTrackerInInventory(trackerId, carried(user), level);
            if (stack == null) continue;
            item.setAtEntity(stack, user.getId(), level, KnownItemState.ENTITY_HAS_ITEM,
                    tracker -> carried(user).anyMatch(ItemTracking.trackerIdCheck(tracker)));
            mark.teleportTo(level, user.getX(), user.getEyeY(), user.getZ(), Set.of(), mark.getYRot(), mark.getXRot());
        }
    }

    private static Stream<ItemStack> carried(Player user) {
        Inventory inventory = user.getInventory();
        return IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem);
    }

    static void transfer(SoundMark mark, BlockPos pos) {
        LivingEntity user = mark.user();
        if (user == null) return;
        entries(user).getCompound(mark.getStringUUID()).remove("item");
        stop((ServerLevel) user.level(), mark.tracker);
        mark.unindexItem();
        mark.tracker = null;
        mark.block = pos.immutable();
        mark.setPos(anchor(mark));
    }

    private static void stop(ServerLevel level, UUID id) {
        ItemTracker tracker = ItemTracking.getItemTracker(id, level);
        if (tracker != null && CONTEXT.equals(tracker.context)) ItemTracking.getItemTracking(level).stopTracking(id, level);
    }

    static void remove(LivingEntity user, SoundMark mark) {
        if (mark.body != null && ((ServerLevel) mark.level()).getEntity(mark.body) instanceof LivingEntity carrier) {
            CompoundTag data = carrier.getPersistentData();
            if (data.hasUUID(CONTEXT) && data.getUUID(CONTEXT).equals(mark.getUUID())) data.remove(CONTEXT);
        }
        if (mark.tracker != null) stop((ServerLevel) mark.level(), mark.tracker);
        if (user != null) entries(user).remove(mark.getStringUUID());
        mark.discard();
    }

    private static void forget(LivingEntity user, String id) {
        CompoundTag entry = entries(user).getCompound(id);
        if (entry.hasUUID("item")) stop((ServerLevel) user.level(), entry.getUUID("item"));
        entries(user).remove(id);
    }

    static void expire(LivingEntity user) {
        CompoundTag marks = entries(user);
        for (String id : List.copyOf(marks.getAllKeys())) {
            if (marks.getCompound(id).getLong("expires") <= user.level().getGameTime()) forget(user, id);
        }
    }

    static void clear(LivingEntity user) {
        for (SoundMark mark : loaded(user)) remove(user, mark);
        for (String id : List.copyOf(entries(user).getAllKeys())) forget(user, id);
    }

    static ConditionCheck checkDetonation(LivingEntity user) {
        return detonate(user, false);
    }

    static boolean detonate(LivingEntity user) {
        return detonate(user, true).isPositive();
    }

    private static ConditionCheck detonate(LivingEntity user, boolean perform) {
        StandPower power = InASilentWayAddon.power(user);
        if (power == null) return ConditionCheck.NEGATIVE;
        Ability ability = power.getAbility("detonate");
        float fee = power.getStaminaCostShare(StandStaminaCostFactors.apply(ability, power, DETONATION_COST, false));
        boolean fired = false;
        boolean shortBar = false;
        boolean inRange = false;
        for (SoundMark mark : loaded(user)) {
            if (mark.distanceToSqr(user) > 24 * 24) continue;
            inRange = true;
            Entity target = mark.detonationTarget(user);
            if (target == null) continue;
            if (!canPay(power, mark.sound().stamina(), fired ? 0 : fee)) {
                shortBar = true;
                continue;
            }
            if (!perform) return ConditionCheck.POSITIVE;
            if (!fired) StandAbilityStamina.consume(ability, power, DETONATION_COST, false);
            mark.detonate(user, target);
            fired = true;
        }
        if (fired) return ConditionCheck.POSITIVE;
        if (shortBar) return SHORT_BAR;
        return inRange ? ConditionCheck.createNegative(Component.translatableWithFallback(
                "rotp_inasilentway.message.no_target", "No target")) : ConditionCheck.NEGATIVE;
    }
}
