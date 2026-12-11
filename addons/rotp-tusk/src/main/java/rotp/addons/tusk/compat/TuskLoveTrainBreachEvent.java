package rotp.addons.tusk.compat;

import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;
import rotp.addons.tusk.entity.TuskEntity;

public final class TuskLoveTrainBreachEvent extends Event {
    public final TuskEntity tusk;
    public final Player defender;
    public final Stage stage;
    public final boolean execution;

    public TuskLoveTrainBreachEvent(TuskEntity tusk, Player defender, Stage stage, boolean execution) {
        this.tusk = tusk;
        this.defender = defender;
        this.stage = stage;
        this.execution = execution;
    }

    public enum Stage {
        START,
        OPEN,
        COMPLETE,
        CANCEL,
        END
    }
}
