package rotp.addons.ger.client;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionRise.Rise;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * The local player's own way through the rise at the end of the evolution: the server holds them on it
 * (GerEvolutionRise), here they follow it by the client's clock. The camera stays theirs.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, value = Dist.CLIENT)
final class GerEvolutionRiseClient {
    /** What is left each tick of the way between where they were taken up here and where the server took them up. */
    private static final double APART_LEFT_PER_TICK = 0.8D;
    private static final double MOVED_AWAY_BLOCKS = 2.0D;

    /** Null while they are not held. */
    @Nullable private static Rise rise;
    private static Vec3 apart = Vec3.ZERO;
    private static int syncedElapsed;
    private static int elapsed;
    private static boolean movedAway;

    private GerEvolutionRiseClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Rise now = player != null && minecraft.level != null && minecraft.gameMode != null ? riseOf(player) : null;
        if (now == null) {
            rise = null;
            movedAway = false;
            return;
        }
        if (movedAway || rise != null
                && player.position().distanceToSqr(rise.at(elapsed).add(apart)) > MOVED_AWAY_BLOCKS * MOVED_AWAY_BLOCKS) {
            // Teleported: the server lets go of them too, and its word is still on the way.
            rise = null;
            movedAway = true;
            return;
        }
        if (minecraft.isPaused() || TimeStopState.shouldFreezeClientEntity(player)) {
            return;
        }
        int synced = GoldExperienceRequiemAddon.playerState(player).evolutionElapsed();
        if (rise == null) {
            syncedElapsed = synced;
            elapsed = synced;
            apart = player.position().subtract(now.at(elapsed));
        }
        else {
            Vec3 place = rise.at(elapsed).add(apart);
            // Never behind what the server has said, and never back.
            elapsed = Math.min(elapsed + 1, GerEvolutionTimeline.TOTAL);
            if (synced != syncedElapsed) {
                syncedElapsed = synced;
                elapsed = Math.max(elapsed, synced);
            }
            if (!now.equals(rise)) {
                apart = place.subtract(now.at(elapsed));
            }
        }
        rise = now;
        apart = apart.scale(APART_LEFT_PER_TICK);
        player.setPos(now.at(elapsed).add(apart));
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (rise == null || event.getEntity() != Minecraft.getInstance().player) {
            return;
        }
        holdStill(event.getInput());
    }

    /** They walk, jump and crouch no more. */
    static void holdStill(Input input) {
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @Nullable
    private static Rise riseOf(LocalPlayer player) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        return state.isEvolving() ? state.rise() : null;
    }
}
