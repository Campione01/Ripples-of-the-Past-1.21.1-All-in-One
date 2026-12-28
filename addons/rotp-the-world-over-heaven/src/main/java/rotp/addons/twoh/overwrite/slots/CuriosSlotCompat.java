package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

public final class CuriosSlotCompat {
    private static final Map<LivingEntity, Integer> RESIZE_TICK = new WeakHashMap<>();

    private CuriosSlotCompat() {}

    static List<String> slotIds() {
        return CuriosApi.getSlots(false).keySet().stream().sorted().toList();
    }

    /** Curios' own count before the overwrite, even when a negative write has left zero slots. */
    public interface NaturalSlots {
        int twoh$naturalSlots();
    }

    static List<CuriosSlotOverwrites.SlotView> slots(LivingEntity target) {
        return CuriosApi.getCuriosInventory(target).map(inventory -> inventory.getCurios().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> {
                    var slot = entry.getValue();
                    int count = slot.getSlots();
                    int natural = slot.getModifiers().containsKey(CuriosSlotOverwrites.ID)
                            ? ((NaturalSlots) slot).twoh$naturalSlots() : count;
                    return new CuriosSlotOverwrites.SlotView(entry.getKey(), count, natural);
                })
                .toList()).orElseGet(List::of);
    }

    static List<ItemStack> worn(LivingEntity target) {
        var worn = new ArrayList<ItemStack>();
        CuriosApi.getCuriosInventory(target).ifPresent(inventory -> {
            for (var slot : inventory.getCurios().values()) {
                for (var stacks : List.of(slot.getStacks(), slot.getCosmeticStacks())) {
                    for (int index = 0; index < stacks.getSlots(); index++) worn.add(stacks.getStackInSlot(index));
                }
            }
        });
        return worn;
    }

    static List<Cell> cells(LivingEntity body, int most) {
        return CuriosApi.getCuriosInventory(body).map(inventory -> inventory.getCurios().entrySet().stream()
                .filter(entry -> entry.getValue().isVisible()).sorted(Map.Entry.comparingByKey())
                .flatMap(entry -> Stream.concat(places(body, entry.getKey(), entry.getValue().getStacks(), false),
                        entry.getValue().hasCosmetic() ? places(body, entry.getKey(), entry.getValue().getCosmeticStacks(), true)
                                : Stream.empty()))
                .limit(most).toList()).orElseGet(List::of);
    }

    private static Stream<Cell> places(LivingEntity body, String kind, IDynamicStackHandler stacks, boolean cosmetic) {
        return IntStream.range(0, stacks.getSlots())
                .mapToObj(number -> new CurioCell(CellRef.curio(body.getUUID(), kind, number, cosmetic), body, stacks, number));
    }

    @Nullable
    static Cell cell(LivingEntity body, CellRef ref) {
        boolean cosmetic = ref.slot() < 0;
        int number = cosmetic ? -1 - ref.slot() : ref.slot();
        return CuriosApi.getCuriosInventory(body).flatMap(inventory -> inventory.getStacksHandler(ref.kind()))
                .map(slot -> cosmetic ? slot.getCosmeticStacks() : slot.getStacks())
                .filter(stacks -> number < stacks.getSlots())
                .map(stacks -> new CurioCell(ref, body, stacks, number)).orElse(null);
    }

    /** Curios itself finds out in its next tick what has changed here: it tells the clients and starts or ends what the thing does. */
    private static final class CurioCell extends Cell {
        private final LivingEntity body;
        private final IDynamicStackHandler stacks;
        private final int number;

        private CurioCell(CellRef ref, LivingEntity body, IDynamicStackHandler stacks, int number) {
            super(ref);
            this.body = body;
            this.stacks = stacks;
            this.number = number;
        }

        @Override
        public ItemStack stack() {
            return stacks.getStackInSlot(number);
        }

        @Override
        public int limit(ItemStack stack) {
            return Math.min(stacks.getSlotLimit(number), stack.getMaxStackSize());
        }

        @Override
        boolean accepts(ItemStack stack) {
            return stacks.isItemValid(number, stack);
        }

        @Override
        void set(ItemStack stack) {
            stacks.setStackInSlot(number, stack);
        }

        @Override
        void changed() {}

        @Override
        ServerLevel level() {
            return (ServerLevel) body.level();
        }

        @Override
        Vec3 place() {
            return body.position();
        }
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

    static void forget(LivingEntity wearer) {
        RESIZE_TICK.remove(wearer);
    }

    public static boolean recentlyResized(LivingEntity wearer) {
        // Curios can defer its update until one tick after clearing cached modifiers.
        Integer changeTick = RESIZE_TICK.get(wearer);
        return changeTick != null && (wearer.tickCount == changeTick || wearer.tickCount - 1 == changeTick);
    }
}
