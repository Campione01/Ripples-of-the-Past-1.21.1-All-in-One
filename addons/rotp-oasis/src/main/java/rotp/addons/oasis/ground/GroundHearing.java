package rotp.addons.oasis.ground;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.GameEventTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.network.HeardPayload;

/** What a wearer hears through the ground: steps, blows and shots, not who creeps or stands still. Server only. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class GroundHearing {
    private static final List<Holder<GameEvent>> HEARD = List.of(GameEvent.STEP, GameEvent.HIT_GROUND,
            GameEvent.ENTITY_DAMAGE, GameEvent.ENTITY_DIE, GameEvent.PROJECTILE_SHOOT, GameEvent.EXPLODE);
    /** Every suit that is worn: one that is not listening can still be deafened. */
    private static final Set<OasisControllerEntity> WORN = new CopyOnWriteArraySet<>();

    private GroundHearing() {}

    public static void add(OasisControllerEntity stand) {
        WORN.add(stand);
    }

    public static void remove(OasisControllerEntity stand) {
        WORN.remove(stand);
    }

    /** Every suit that is worn now, in any world. Safe to read while one is put on or taken off. */
    public static Set<OasisControllerEntity> worn() {
        return Collections.unmodifiableSet(WORN);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        WORN.clear();
    }

    @SubscribeEvent
    public static void onGameEvent(VanillaGameEvent event) {
        if (WORN.isEmpty() || event.getLevel().isClientSide() || !HEARD.contains(event.getVanillaEvent())) {
            return;
        }
        Entity cause = event.getCause();
        boolean creeps = cause != null && cause.isSteppingCarefully() && event.getVanillaEvent().is(GameEventTags.IGNORE_VIBRATIONS_SNEAKING);
        boolean explosion = event.getVanillaEvent().is(GameEvent.EXPLODE);
        Vec3 at = event.getEventPosition();
        for (OasisControllerEntity stand : WORN) {
            LivingEntity wearer = stand.getUser();
            if (wearer == null || wearer.level() != event.getLevel()) {
                continue;
            }
            double distance = wearer.position().distanceTo(at);
            if (explosion && distance <= OasisSpec.DEAFENED_WITHIN_BLOCKS) {
                stand.deafen();
            }
            else if (!creeps && cause != wearer && distance <= stand.hearsBlocks() && wearer instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, new HeardPayload(at));
            }
        }
    }
}
