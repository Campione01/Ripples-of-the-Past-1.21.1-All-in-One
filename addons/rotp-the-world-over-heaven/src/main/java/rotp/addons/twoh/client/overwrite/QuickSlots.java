package rotp.addons.twoh.client.overwrite;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.page.BlockShapes;
import rotp.addons.twoh.client.overwrite.page.MagnitudeText;
import rotp.addons.twoh.client.overwrite.page.PositionPicker;
import rotp.addons.twoh.overwrite.area.AreaOverwrites;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** What a quick slot holds, in the words the page and the wheel show it by. */
public final class QuickSlots {
    private QuickSlots() {}

    @Nullable
    public static Preset at(List<Preset> slots, int slot) {
        return slot >= 0 && slot < slots.size() ? slots.get(slot) : null;
    }

    @Nullable
    private static WorldModel.RuleDef rule(Preset slot) {
        return slot.world() == null ? null : WorldModel.def(slot.world().ruleIndex());
    }

    /** Null for an empty slot. */
    @Nullable
    public static ResourceLocation icon(@Nullable Preset slot, Defs defs) {
        if (slot == null) {
            return null;
        }
        OpDef op = defs.op(slot.opIndex()).orElse(null);
        WorldModel.RuleDef rule = rule(slot);
        return op != null ? op.icon() : rule != null ? rule.icon() : null;
    }

    /** Null for an empty slot. */
    @Nullable
    public static Component name(@Nullable Preset slot, Defs defs) {
        if (slot == null) {
            return null;
        }
        OpDef op = defs.op(slot.opIndex()).orElse(null);
        WorldModel.RuleDef rule = rule(slot);
        return op != null ? op.name() : rule != null ? rule.nameWith(slot.world()) : null;
    }

    /** What the operation was pinned with and its name does not say: where to, over which area, how far back, or which of its options. */
    @Nullable
    public static Component choice(OpDef op, Preset slot) {
        if (slot.position() != null) {
            return PositionPicker.pinned(slot.position());
        }
        if (EnchantmentChoice.is(op)) {
            return EnchantmentChoice.pinned(EnchantmentChoice.registry(), slot.option(), (int) slot.magnitude());
        }
        if (slot.shape() > 0 && slot.shape() < op.shapes().size()) {
            return BlockShapes.label(op.shapes().get(slot.shape()));
        }
        Component option = op.options().size() > 1 && slot.option() >= 0 && slot.option() < op.options().size()
                ? op.options().get(slot.option()).name() : null;
        if (option != null && op.magnitude() != null && op.id().equals(AreaOverwrites.REWIND)) {
            return Component.translatable("gui.rotp_twoh.external.facts", Component.translatable(
                    "gui.rotp_twoh.cap.unit.seconds", MagnitudeText.slider(op.magnitude(), slot.magnitude())), option);
        }
        return option;
    }
}
