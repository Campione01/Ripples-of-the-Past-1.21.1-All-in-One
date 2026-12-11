package rotp.addons.twoh.overwrite.slots;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

public final class CuriosSlotCompat {
    private static final Map<LivingEntity, Integer> RESIZE_TICK = new WeakHashMap<>();

    private CuriosSlotCompat() {}

    static List<String> slotIds() {
        return CuriosApi.getSlots(false).keySet().stream().sorted().toList();
    }

    static List<CuriosSlotOverwrites.SlotView> slots(LivingEntity target) {
        return CuriosApi.getCuriosInventory(target).map(inventory -> inventory.getCurios().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new CuriosSlotOverwrites.SlotView(entry.getKey(), entry.getValue().getSlots()))
                .toList()).orElseGet(List::of);
    }

    static boolean supports(LivingEntity target, String id) {
        return CuriosApi.getCuriosInventory(target).flatMap(inventory -> inventory.getStacksHandler(id)).isPresent();
    }

    static void change(LivingEntity target, String id, int delta) {
        CuriosApi.getCuriosInventory(target).ifPresent(inventory -> inventory.getStacksHandler(id).ifPresent(slot -> {
            if (delta == 0) {
                remove(target, inventory, slot);
                return;
            }
            ResourceLocation idOfModifier = CuriosSlotOverwrites.ID;
            var previous = slot.getModifiers().get(idOfModifier);
            if (previous != null && previous.amount() == delta) {
                return;
            }
            RESIZE_TICK.put(target, target.tickCount);
            slot.removeModifier(idOfModifier);
            // Keep expanded slots available while Curios deserializes the inventory before TWOH rejoins it.
            slot.addPermanentModifier(new AttributeModifier(idOfModifier, delta, Operation.ADD_VALUE));
            slot.update();
            inventory.handleInvalidStacks();
        }));
    }

    static void prune(LivingEntity target, Set<String> owned) {
        CuriosApi.getCuriosInventory(target).ifPresent(inventory -> inventory.getCurios().forEach((id, slot) -> {
            if (!owned.contains(id)) {
                remove(target, inventory, slot);
            }
        }));
    }

    private static void remove(LivingEntity target, ICuriosItemHandler inventory, ICurioStacksHandler slot) {
        if (slot.getModifiers().containsKey(CuriosSlotOverwrites.ID)) {
            RESIZE_TICK.put(target, target.tickCount);
            slot.removeModifier(CuriosSlotOverwrites.ID);
            slot.update();
            inventory.handleInvalidStacks();
        }
    }

    public static boolean recentlyResized(LivingEntity wearer) {
        // Curios can defer its update until one tick after clearing cached modifiers.
        Integer changeTick = RESIZE_TICK.get(wearer);
        return changeTick != null && (wearer.tickCount == changeTick || wearer.tickCount - 1 == changeTick);
    }
}
