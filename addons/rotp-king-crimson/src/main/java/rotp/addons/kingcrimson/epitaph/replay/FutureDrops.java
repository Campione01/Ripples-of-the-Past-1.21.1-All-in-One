package rotp.addons.kingcrimson.epitaph.replay;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.mixin.epitaph.LivingStateAccessor;
import rotp.addons.kingcrimson.mixin.epitaph.MobMindAccessor;

/**
 * A foreseen death drops the room's ordinary loot and the body's native protected drops. What the body has on it and in
 * its bag drops as the room saw it, or, when somebody has taken or added something since, by itself. The foreseen
 * experience is awarded. The drops event and the experience event of other mods run once, here, for real.
 */
public final class FutureDrops {
    private FutureDrops() {}

    /** From the head of the loot of a death: true when the foreseen loot took its place. */
    public static boolean drop(LivingEntity dying, ServerLevel level, DamageSource source) {
        for (EpitaphSession session : EpitaphSessions.all()) {
            RecordedOp.Death foreseen = session.takeForeseenDeath(dying);
            if (foreseen != null) {
                drop(session, foreseen, dying, level, source);
                return true;
            }
        }
        return false;
    }

    private static void drop(EpitaphSession session, RecordedOp.Death foreseen, LivingEntity dying, ServerLevel level,
            DamageSource source) {
        LivingStateAccessor state = (LivingStateAccessor) dying;
        List<ItemEntity> drops = new ArrayList<>();
        List<ItemStack> things = EpitaphProtectedItems.nativeDropStacks(dying);
        boolean asForeseen = foreseen.carried() == null || isSame(foreseen.carried(), things);
        for (RecordedOp.Drop drop : foreseen.drops()) {
            if (EpitaphProtectedItems.protects(drop.stack()) || drop.own() && !asForeseen) {
                continue;
            }
            ItemEntity item = EntityType.ITEM.create(level);
            if (item == null) {
                continue;
            }
            CompoundTag data = drop.data().copy();
            session.room().uuids().toReals(data);
            item.load(data);
            if (!EpitaphProtectedItems.protectsDrop(item)) {
                item.setId(drop.child().id());
                drops.add(item);
            }
        }
        boolean byPlayer = state.kingCrimson$lastHurtByPlayerTime() > 0;
        Set<ItemStack> byThemselves = Collections.newSetFromMap(new IdentityHashMap<>());
        things.stream().filter(stack -> !stack.isEmpty() && (!asForeseen || EpitaphProtectedItems.protects(stack)))
                .forEach(byThemselves::add);
        List<ItemEntity> natural = naturalDrops(dying, level, source, state, byPlayer, byThemselves);
        drops.addAll(natural);
        if (!CommonHooks.onLivingDrops(dying, source, drops, byPlayer)) {
            for (ItemEntity item : drops) {
                if (EpitaphProtectedItems.protectsDrop(item) && !natural.contains(item)) {
                    continue;
                }
                if (level.addFreshEntity(item)) {
                    session.registerFree(item);
                }
            }
        }
        if (foreseen.experience() > 0) {
            int reward = EventHooks.getExperienceDrop(dying, state.kingCrimson$lastHurtByPlayer(), foreseen.experience());
            ExperienceOrb.award(level, dying.position(), reward);
        }
    }

    /** Whether these are the same things, but for what the real hits have done to them. The protected ones are not asked. */
    private static boolean isSame(List<ItemStack> foreseen, List<ItemStack> real) {
        List<ItemStack> left = unworn(foreseen);
        for (ItemStack stack : unworn(real)) {
            for (ItemStack other : left) {
                if (ItemStack.isSameItemSameComponents(stack, other)) {
                    int count = Math.min(stack.getCount(), other.getCount());
                    stack.shrink(count);
                    other.shrink(count);
                }
            }
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return left.stream().allMatch(ItemStack::isEmpty);
    }

    private static List<ItemStack> unworn(List<ItemStack> stacks) {
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty() && !EpitaphProtectedItems.protects(stack)) {
                ItemStack copy = stack.copy();
                copy.remove(DataComponents.DAMAGE);
                copy.remove(DataComponents.CHARGED_PROJECTILES);
                copies.add(copy);
            }
        }
        return copies;
    }

    // Of these stacks of the body, the ones that fall by themselves.
    private static List<ItemEntity> naturalDrops(LivingEntity dying, ServerLevel level, DamageSource source,
            LivingStateAccessor state, boolean byPlayer, Set<ItemStack> originals) {
        if (originals.isEmpty()) {
            return List.of();
        }

        Map<EquipmentSlot, ItemStack> ordinaryEquipment = new EnumMap<>(EquipmentSlot.class);
        Map<EquipmentSlot, Float> ordinaryChances = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = dying.getItemBySlot(slot);
            if (!stack.isEmpty() && !originals.contains(stack)) {
                ordinaryEquipment.put(slot, stack);
            }
        }
        var inventory = dying instanceof InventoryCarrier carrier ? carrier.getInventory() : null;
        List<ItemStack> inventoryBefore = inventory != null ? new ArrayList<>(inventory.getItems()) : List.of();
        List<ItemEntity> captured = new ArrayList<>();
        Collection<ItemEntity> outer = dying.captureDrops(captured);
        try {
            // The rest already came from the room. The drop chances of what falls by itself stay native.
            if (dying instanceof Mob mob) {
                for (EquipmentSlot slot : ordinaryEquipment.keySet()) {
                    ordinaryChances.put(slot, ((MobMindAccessor) mob).kingCrimson$getEquipmentDropChance(slot));
                    mob.setDropChance(slot, 0.0F);
                }
            }
            if (state.kingCrimson$shouldDropLoot() && level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
                state.kingCrimson$dropCustomDeathLoot(level, source, byPlayer);
            }
            state.kingCrimson$dropEquipment();
        }
        finally {
            dying.captureDrops(outer);
            if (dying instanceof Mob mob) {
                ordinaryChances.forEach(mob::setDropChance);
            }
            ordinaryEquipment.forEach((slot, stack) -> {
                if (dying.getItemBySlot(slot) != stack) {
                    dying.setItemSlot(slot, stack);
                }
            });
            if (inventory != null) {
                for (int slot = 0; slot < inventoryBefore.size(); slot++) {
                    ItemStack stack = inventoryBefore.get(slot);
                    if (!stack.isEmpty() && !originals.contains(stack) && inventory.getItem(slot) != stack) {
                        inventory.setItem(slot, stack);
                    }
                }
            }
        }
        // Native equipment and horse slots pass their actual stack to spawnAtLocation.
        captured.removeIf(item -> !originals.contains(item.getItem()));
        return captured;
    }
}
