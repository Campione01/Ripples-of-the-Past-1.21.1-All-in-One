package rotp.addons.madeinheaven;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.madeinheaven.state.TimeAccelerationService;
import rotp.addons.madeinheaven.state.TimeAccelerationState;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Made in Heaven's rows of the Disabler table, on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>MH1, time: another user's acceleration whose time runs where the press is (the Overworld for a climb, every
 * dimension for a catch-up that runs in all of them) ends: a climb as its owner's clear, a catch-up as a manual stop.
 * The session has no place of its own: it acts on the whole of each level it covers.</li>
 * <li>MH2: 1.16's burst of locks is gone (DECISIONS round 3); what holds the world during the cinematic is the
 * universe ending and forming around everyone, not a state on the ones in range, and it stays.</li>
 * <li>MH3: Time Aura is a held action (the nine-second block refuses it) and the dash's afterimages last five ticks.</li>
 * <li>The visions of fate stay: only Time Erase and Return to Zero change what a vision foresees (DECISIONS round 2).
 * The new universe's tells are finished results and stay.</li>
 * </ul>
 */
@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class MadeInHeavenNullification {
    private MadeInHeavenNullification() {}

    @SubscribeEvent
    public static void onTime(StandNullificationEvent.Time event) {
        MinecraftServer server = event.getLevel().getServer();
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(server.overworld());
        if (state.hasSession() && state.covers(event.getLevel()) && !event.isCaster(state.ownerUuid())) {
            TimeAccelerationService.nullify(server);
        }
    }
}
