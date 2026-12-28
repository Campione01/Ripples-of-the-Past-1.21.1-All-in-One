package rotp.addons.twoh.overwrite.slots;

import java.util.List;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import rotp.addons.twoh.compat.CuriosHooks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

public final class CuriosSlotOverwrites {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "curios_slots");
    private static final int MAX_DELTA = 8;

    private CuriosSlotOverwrites() {}

    /** Whether Curios is here with every place the slot overwrite hangs on. Without it the overwrite is not offered. */
    public static boolean loaded() {
        return ModList.get().isLoaded("curios") && CuriosHooks.present();
    }

    public static List<String> slotIds() {
        return loaded() ? CuriosSlotCompat.slotIds() : List.of();
    }

    public static List<SlotView> slots(LivingEntity target) {
        return loaded() ? CuriosSlotCompat.slots(target) : List.of();
    }

    /** What he wears in Curios slots; the stacks themselves. */
    public static List<ItemStack> worn(LivingEntity target) {
        return loaded() ? CuriosSlotCompat.worn(target) : List.of();
    }

    /** The places of the body that its wearer sees in the Curios window, free ones too; {@code most} at the most. */
    static List<Cell> cells(LivingEntity body, int most) {
        return loaded() ? CuriosSlotCompat.cells(body, most) : List.of();
    }

    /** Null where the body has no such place any more: the number of its slots can shrink. */
    @Nullable
    static Cell cell(LivingEntity body, CellRef ref) {
        return loaded() ? CuriosSlotCompat.cell(body, ref) : null;
    }

    public static boolean supports(LivingEntity target, String slot) {
        return loaded() && CuriosSlotCompat.supports(target, slot);
    }

    public static Range limits(ServerPlayer author) {
        var limits = TwohCorpseLimits.limitsFor(author, ID);
        return new Range((int) Math.ceil(Math.max(-MAX_DELTA, limits.number("min", -MAX_DELTA))),
                (int) Math.floor(Math.min(MAX_DELTA, limits.number("max", MAX_DELTA))));
    }

    public static boolean canWrite(ServerPlayer author, LivingEntity target, String slot, int delta) {
        if (!loaded() || !(target.level() instanceof ServerLevel) || !target.isAlive() || delta == 0) {
            return false;
        }
        Range range = limits(author);
        return delta >= range.min() && delta <= range.max() && CuriosSlotCompat.supports(target, slot);
    }

    public static void attach(LivingEntity target, String slot, int delta) {
        if (loaded() && target.level() instanceof ServerLevel && delta >= -MAX_DELTA && delta <= MAX_DELTA) {
            CuriosSlotCompat.change(target, slot, delta);
        }
    }

    public static void detach(LivingEntity target, String slot) {
        if (loaded() && target.level() instanceof ServerLevel) {
            CuriosSlotCompat.change(target, slot, 0);
        }
    }

    public static void forget(LivingEntity target) {
        if (loaded()) {
            CuriosSlotCompat.forget(target);
        }
    }

    public static void reconcile(LivingEntity target) {
        if (loaded() && target.level() instanceof ServerLevel) {
            var ownedSlots = OverwriteStates.records(target).stream()
                    .filter(record -> record.operation().equals(ID))
                    .map(OverwriteStates.StateRecord::option)
                    .collect(Collectors.toSet());
            CuriosSlotCompat.prune(target, ownedSlots);
        }
    }

    public record SlotView(String id, int count, int natural) {
        public int after(int delta) {
            return Math.clamp((long) natural + delta, 0, Integer.MAX_VALUE);
        }
    }

    public record Range(int min, int max) {}
}
