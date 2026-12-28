package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.PositionTrail;
import rotp.addons.twoh.overwrite.past.PastDeed.Fell;
import rotp.addons.twoh.overwrite.past.PastDeed.Moved;

/** Where a being was before it was elsewhere: teleports, other worlds, falls. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class PastPlaces {
    /** Who hits the ground just now. An ender pearl hurts like a fall without one. */
    @Nullable private static LivingEntity landing;
    private static float fallBlocks;
    private static long landingAt;

    private PastPlaces() {}

    private static Moved from(LivingEntity being, boolean crossed) {
        return new Moved(being.level().dimension(), being.position(), being.getYRot(), being.getXRot(), crossed);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void teleported(EntityTeleportEvent event) {
        if (event.getEntity() instanceof LivingEntity being && PastWatch.watches(being)) comparePlaces(being);
    }

    private static void comparePlaces(LivingEntity being) {
        Moved from = from(being, false);
        double leastBlocks = PastRules.current().log().leastMoveBlocks();
        PastWatch.later(() -> {
            if (being.isAlive() && being.level().dimension().equals(from.dimension())
                    && being.position().distanceToSqr(from.place()) >= leastBlocks * leastBlocks) {
                PastLogs.add(being, Optional.empty(), from);
            }
        });
    }

    /** On the other side everything but a player is a new body, which takes along what the old one had when it left. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void crossed(EntityTravelToDimensionEvent event) {
        if (!(event.getEntity() instanceof LivingEntity being) || !PastWatch.watches(being)) return;
        ServerLevel here = (ServerLevel) being.level();
        if (event.getDimension().equals(here.dimension())) {
            comparePlaces(being);
            return;
        }
        PastEntry entry = PastLogs.add(being, Optional.empty(), from(being, true));
        PastWatch.later(() -> {
            if (being.isRemoved() || being.level() != here) return;
            PastLogs.orNew(being).remove(entry);
            PastLogs.tidy(being);
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void lands(LivingFallEvent event) {
        if (!PastWatch.isOn() || event.getEntity().level().isClientSide()) return;
        landing = event.getEntity();
        fallBlocks = event.getDistance();
        landingAt = PastWatch.now(landing);
    }

    /** Takes what the ground did at the end of a fall; false when this hit was none. */
    static boolean fell(LivingEntity being, float health, float golden) {
        if (landing != being || landingAt != PastWatch.now(being)) return false;
        landing = null;
        Level level = being.level();
        Vec3 straightUp = being.position().add(0, Math.min(fallBlocks, level.getMaxBuildHeight() - being.getY()), 0);
        PastLogs.add(being, Optional.empty(), new Fell(level.dimension(), PositionTrail.stoodBeforeFall(being).orElse(straightUp),
                health, golden));
        return true;
    }

    static void forget() {
        landing = null;
    }
}
