package rotp.addons.twoh;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.net.GrabBlinkPositionPayload;
import rotp.addons.twoh.net.GrabInPlacePayload;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohGrabBlinkSync {
    private static final Map<LivingEntity, GripAnchor> ANCHORS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private record GripAnchor(int carrierId, Vec3 position) {}

    private TwohGrabBlinkSync() {}

    static void snap(LivingEntity entity, Vec3 destination) {
        if (entity instanceof ServerPlayer player) {
            player.teleportTo(destination.x, destination.y, destination.z);
        } else {
            entity.setPos(destination);
        }
        if (entity instanceof StandEntity stand) {
            stand.resetManualOffset();
        }
        TimeStopState.repinOrReleaseOnServer(entity);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity,
                new GrabBlinkPositionPayload(entity.getId(), destination));
    }

    static void anchor(LivingEntity target, StandEntity stand, Vec3 position) {
        update(target, stand.getId(), position, true);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target,
                new GrabInPlacePayload(target.getId(), stand.getId(), position, true));
    }

    public static Vec3 gripPosition(LivingEntity target, LivingEntity carrier, Vec3 normal) {
        GripAnchor anchor = ANCHORS.get(target);
        return anchor != null && carrier != null && carrier.getId() == anchor.carrierId() ? anchor.position() : normal;
    }

    public static void clearAnchor(LivingEntity target) {
        GripAnchor old = ANCHORS.remove(target);
        if (old != null && target.level() instanceof ServerLevel) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(target,
                    new GrabInPlacePayload(target.getId(), old.carrierId(), old.position(), false));
        }
    }

    public static void update(LivingEntity target, int carrierId, Vec3 position, boolean anchored) {
        if (anchored) {
            ANCHORS.put(target, new GripAnchor(carrierId, position));
        } else {
            ANCHORS.remove(target);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof LivingEntity target) {
            GripAnchor anchor = ANCHORS.get(target);
            if (anchor != null) {
                PacketDistributor.sendToPlayer(viewer,
                        new GrabInPlacePayload(target.getId(), anchor.carrierId(), anchor.position(), true));
            }
        }
    }
}