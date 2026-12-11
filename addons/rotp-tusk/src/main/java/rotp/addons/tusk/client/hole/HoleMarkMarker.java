package rotp.addons.tusk.client.hole;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;
import rotp.core.client.ui.marker.MarkerRenderer;

/** The icon above a hole-marked target (0.8.0 HoleMarkMarker). */
public final class HoleMarkMarker extends MarkerRenderer {
    public HoleMarkMarker(Minecraft mc) {
        super("tusk_hole_mark", mc);
    }

    @Override
    protected boolean shouldRender() {
        TuskState state = mc.player != null ? TuskAddon.state(mc.player) : null;
        return state != null && state.getAct() != TuskAddon.ACT_1 && state.holeMark().target() != null;
    }

    @Override
    protected void updatePositions(List<MarkerInstance> list, float partial) {
        TuskState state = mc.player != null ? TuskAddon.state(mc.player) : null;
        LivingEntity target = state != null ? state.holeMark().target() : null;
        if (target != null) {
            list.add(new MarkerInstance(target.getPosition(partial).add(0.0, target.getBbHeight() + 0.35, 0.0), true));
        }
    }
}
