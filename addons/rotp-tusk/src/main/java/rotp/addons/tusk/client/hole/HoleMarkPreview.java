package rotp.addons.tusk.client.hole;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientState;
import rotp.addons.tusk.state.TuskState;
import rotp.core.client.ui.hud_power.PowerHud;

/** The entity the hole mark would take, outlined in orange (0.8.0 HoleMarkPreview). */
public final class HoleMarkPreview {
    public static final int COLOR = 0xFF80C0;
    public static final int RECALL_COLOR = 0xFFD83D;

    public static boolean selected(Entity entity) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !(entity instanceof LivingEntity) || entity.isRemoved()) {
            return false;
        }
        TuskState state = TuskAddon.state(player);
        if (state == null || state.getAct() == TuskAddon.ACT_1 || state.isChangingAct() || state.holeMark().active()
                || !TuskClientState.summoned(player) || state.holeMark().selected() != entity) {
            return false;
        }
        return !Act3HoleClient.recallSelected(entity) || PowerHud.abilityHUDInstance.isAbilitySelected("tusk_hole_mark");
    }

    private HoleMarkPreview() {}
}
