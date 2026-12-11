package rotp.addons.twoh.overwrite.slots;

import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

public final class CuriosSlotOverwrites {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "curios_slots");
    private static final int MAX_DELTA = 8;

    private CuriosSlotOverwrites() {}

    public static boolean loaded() {
        return ModList.get().isLoaded("curios");
    }

    public static List<String> slotIds() {
        return loaded() ? CuriosSlotCompat.slotIds() : List.of();
    }

    public static List<SlotView> slots(LivingEntity target) {
        return loaded() ? CuriosSlotCompat.slots(target) : List.of();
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

    public static void reconcile(LivingEntity target) {
        if (loaded() && target.level() instanceof ServerLevel) {
            var ownedSlots = OverwriteStates.records(target).stream()
                    .filter(record -> record.operation().equals(ID))
                    .map(OverwriteStates.StateRecord::option)
                    .collect(Collectors.toSet());
            CuriosSlotCompat.prune(target, ownedSlots);
        }
    }

    public record SlotView(String id, int count) {}

    public record Range(int min, int max) {}
}
