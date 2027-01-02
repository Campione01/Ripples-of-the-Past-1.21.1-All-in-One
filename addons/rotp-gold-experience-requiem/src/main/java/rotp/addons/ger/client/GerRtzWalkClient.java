package rotp.addons.ger.client;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import rotp.addons.ger.network.GerRtzPayloads.GhostTrail;
import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * The local player's own way back in the show of somebody else's Return to Zero: the server leads them along it
 * (GerRtzHolds), here they follow it by the client's clock. Where they look stays theirs. It goes by the show they are led in,
 * not by the one that is drawn, which can be another's.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, value = Dist.CLIENT)
public final class GerRtzWalkClient {
    /** Null while no show holds them. */
    @Nullable private static StartPayload show;
    @Nullable private static ClientLevel level;
    private static int elapsed;
    /** Whether the server has said that they are held: it says so a tick after the show begins, and when it lets go of them. */
    private static boolean heldBefore;

    private GerRtzWalkClient() {}

    public static void start(StartPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        if (payload.elapsedTicks() == 0) {
            toTheBeginning(payload, minecraft.level, player);
        }
        if (wayOf(payload, player) != null) {
            show = payload;
            level = minecraft.level;
            elapsed = payload.elapsedTicks();
            heldBefore = false;
        }
    }

    /** The zero has put everybody at their goal already, in the tick this comes from: from there they would glide to their way. */
    private static void toTheBeginning(StartPayload payload, ClientLevel level, LocalPlayer player) {
        for (GhostTrail trail : payload.trails()) {
            Entity body = trail.poses().size() > 1 ? level.getEntity(trail.entityId()) : null;
            if (body != null && body != player) {
                GhostPose pose = trail.poses().getFirst();
                Vec3 place = pose.position();
                body.moveTo(place.x, place.y, place.z, pose.yRot(), pose.xRot());
                body.lerpTo(place.x, place.y, place.z, pose.yRot(), pose.xRot(), 1);
            }
        }
    }

    public static void stop(UUID owner) {
        if (show != null && show.owner().equals(owner)) {
            show = null;
            level = null;
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (show == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        List<GhostPose> way = player != null && player.isAlive() && minecraft.level == level ? wayOf(show, player) : null;
        boolean held = player != null && GerDisablerClientState.isDisabled(player.getId());
        if (way == null || elapsed >= GerRtzClientState.presentationTotalTicks(show) || heldBefore && !held) {
            stop(show.owner());
            return;
        }
        heldBefore |= held;
        if (minecraft.isPaused() || TimeStopState.shouldFreezeClientEntity(player)) {
            return;
        }
        elapsed++;
        if (player.isPassenger()) {
            return;
        }
        player.setPos(GhostPose.along(way, show.walkTicks(), elapsed).position());
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        // no picture of the inside of a wall over the screen where the way leads through one
        player.noPhysics = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (show != null && event.getEntity() == Minecraft.getInstance().player) {
            GerEvolutionRiseClient.holdStill(event.getInput());
        }
    }

    @Nullable
    private static List<GhostPose> wayOf(StartPayload payload, LocalPlayer player) {
        for (GhostTrail trail : payload.trails()) {
            if (trail.entityId() == player.getId()) {
                return trail.poses();
            }
        }
        return null;
    }
}
