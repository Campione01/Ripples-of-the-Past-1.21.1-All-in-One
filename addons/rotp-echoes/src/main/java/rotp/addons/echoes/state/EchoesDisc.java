package rotp.addons.echoes.state;

import net.minecraft.world.item.CreativeModeTab.TabVisibility;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import rotp.addons.echoes.init.EchoesDataComponents;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;
import rotp.core.powersystem.standpower.StandInstance;

public final class EchoesDisc {
    private EchoesDisc() {}

    /** The held form travels through core extraction copies before the disc is written. */
    public interface Snapshot {
        int echoes$reached();
        void echoes$setReached(int act);
    }

    private static StandInstance form(StandInstance original, int act) {
        StandInstance result = new StandInstance(EchoesForms.typeOf(act));
        for (var part : StandInstance.StandPart.values()) {
            if (!original.hasPart(part)) result.removePart(part);
        }
        result.setCustomSkin(original.getSelectedSkin());
        return result;
    }

    public static void write(ItemStack stack, StandInstance original) {
        int act = EchoesForms.actOf(original.getStandType());
        if (act < 0) return;
        int reached = Math.max(act, ((Snapshot) original).echoes$reached());
        // ACT1 is written for every form; the client draws the EchoesTeam's Echoes icon on this disc (EchoesDiscIcon).
        stack.set(ModItemDataComponents.DISC_STAND.get(), new StandWrittenOnDisc(form(original, 1)));
        stack.set(EchoesDataComponents.REACHED_ACT.get(), reached);
    }

    public static void convert(ItemStack stack) {
        if (!stack.is(ModItems.STAND_DISC.get()) || stack.has(EchoesDataComponents.REACHED_ACT.get())) return;
        StandWrittenOnDisc old = stack.get(ModItemDataComponents.DISC_STAND.get());
        if (old != null && old.isValid()) write(stack, old.getInstance());
    }

    public static StandWrittenOnDisc read(ItemStack stack, StandWrittenOnDisc stored) {
        Integer act = stack.get(EchoesDataComponents.REACHED_ACT.get());
        if (act == null || stored == null || !stored.isValid()) return stored;
        StandInstance original = stored.getInstance();
        return EchoesForms.actOf(original.getStandType()) == 1
                ? new StandWrittenOnDisc(form(original, act)) : stored;
    }

    public static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (!event.getTabKey().equals(ModItems.MAIN_TAB.getKey())) return;
        event.getParentEntries().stream().filter(EchoesDisc::extraForm).toList()
                .forEach(stack -> event.remove(stack, TabVisibility.PARENT_TAB_ONLY));
        event.getSearchEntries().stream().filter(EchoesDisc::extraForm).toList()
                .forEach(stack -> event.remove(stack, TabVisibility.SEARCH_TAB_ONLY));
    }

    private static boolean extraForm(ItemStack stack) {
        return stack.getOrDefault(EchoesDataComponents.REACHED_ACT.get(), 0) > 0;
    }
}
