package rotp.addons.inasilentway;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.objects_mc.ContainerSlotInput;

/** The special key pressed over an item in a container screen imbues that item, whichever move of the skill row is selected. */
public final class ImbueUnderMouse {
    private ImbueUnderMouse() {}

    /**
     * The move the skill row shows and presses in place of this one: the imbuing of the item under the mouse, or null for
     * its own. Over an item that is the selected move alone, over an empty slot Imbue Item.
     */
    @Nullable
    public static Ability insteadOf(Ability rowMove, Power<?> context) {
        if (!isOverASlot(context)) return null;
        return (itemUnderMouse() ? isSelected(rowMove) : rowMove.name().equals("wae_offhand"))
                ? ((StandPower) context).getAbility("wae_inventory") : null;
    }

    /** Client side: the Stand is out and the mouse is over an item, so Imbue Item's own key works on it, selected or not. */
    static boolean isOverAnItem(Power<?> context) {
        return isOverASlot(context) && itemUnderMouse();
    }

    private static boolean isOverASlot(Power<?> context) {
        return context instanceof StandPower power && power.getSummonedStandEntity() != null
                && power.getUser() instanceof Player user && user.level().isClientSide()
                && ContainerSlotInput.cl_HoveredSlot() != null;
    }

    private static boolean itemUnderMouse() {
        Slot slot = Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen ? screen.getSlotUnderMouse() : null;
        return slot != null && slot.hasItem();
    }

    // only the selected slot: the bar over the screen draws every slot that has something to use there
    private static boolean isSelected(Ability rowMove) {
        InputHandler input = InputHandler.getInstance();
        ClientControlScheme controls = input != null ? input.getActiveControlScheme() : null;
        if (controls == null) return false;
        for (ClientControlScheme.Hotbar hotbar : controls.getCurGroup().hotbars) {
            ClientControlScheme.HotbarSlot selected = hotbar.getSelected();
            if (selected != null && selected.hasAbility(rowMove.name())) return true;
        }
        return false;
    }
}
