package rotp.core.client.ui.screen_jojomenu;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.c2s.ClGELifeformButtonPacket;

final class GoldExperienceLifeformSelection {
    private GoldExperienceLifeformSelection() {}

    static void confirm(@Nullable GoldExperienceLifeformState state, @Nullable String id,
            Consumer<ClGELifeformButtonPacket> sender) {
        if (state != null && id != null && state.hasMetLifeform(id)) {
            sender.accept(new ClGELifeformButtonPacket(id));
            state.setSelectedFromSync(id);
        }
    }
}
